package io.github.zensu357.camswap

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

data class StreamSyncStatus(
    val stateText: String = "空闲",
    val isPlaying: Boolean = false,
    val reconnectCount: Int = 0,
    val currentUrl: String = "",
    val audioMode: AudioHookMode = AudioHookMode.VIDEO_SYNC
)

@OptIn(UnstableApi::class)
class StreamAudioSyncController(
    private val context: Context,
    private val nativePcmSink: ((ShortArray, Int, Int) -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _status = MutableStateFlow(StreamSyncStatus())
    val status: StateFlow<StreamSyncStatus> = _status.asStateFlow()

    private var player: ExoPlayer? = null
    private var reconnectJob: Job? = null
    private var pcmLoopJob: Job? = null
    private var audioTrack: AudioTrack? = null

    private val sampleRate = 48000
    private val channels = 1

    fun startNetworkStream(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isEmpty()) {
            _status.value = _status.value.copy(stateText = "地址为空")
            return
        }

        reconnectJob?.cancel()
        releasePlayer()

        val exo = ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    val text = when (playbackState) {
                        Player.STATE_IDLE -> "空闲"
                        Player.STATE_BUFFERING -> "缓冲中..."
                        Player.STATE_READY -> "已连接并同步"
                        Player.STATE_ENDED -> "已结束"
                        else -> "未知"
                    }
                    _status.value = _status.value.copy(
                        stateText = text,
                        isPlaying = playbackState == Player.STATE_READY && playWhenReady,
                        currentUrl = url
                    )
                }

                override fun onPlayerError(error: PlaybackException) {
                    scheduleReconnect(url, error.errorCodeName)
                }
            })
        }

        val mediaSource = if (url.startsWith("rtsp://", ignoreCase = true)) {
            RtspMediaSource.Factory()
                .setForceUseRtpTcp(true)
                .createMediaSource(MediaItem.fromUri(Uri.parse(url)))
        } else {
            DefaultMediaSourceFactory(context)
                .createMediaSource(MediaItem.fromUri(Uri.parse(url)))
        }

        exo.setMediaSource(mediaSource)
        exo.prepare()
        exo.playWhenReady = true
        player = exo

        applyAudioMode(EngineModeManager.state.value.audioHookMode)
    }

    fun stopStream() {
        reconnectJob?.cancel()
        pcmLoopJob?.cancel()
        releasePlayer()
        releaseAudioTrack()
        _status.value = _status.value.copy(stateText = "已断开", isPlaying = false)
    }

    fun applyAudioMode(mode: AudioHookMode) {
        pcmLoopJob?.cancel()
        val state = EngineModeManager.state.value

        when (mode) {
            AudioHookMode.MUTE -> {
                player?.volume = 0f
                releaseAudioTrack()
                startMutePcmLoop()
            }

            AudioHookMode.REPLACE -> {
                player?.volume = 0f
                startReplaceAudioLoop(state.customAudioPath)
            }

            AudioHookMode.VIDEO_SYNC -> {
                val vol = if (state.playOriginalAudio && state.audioHookEnabled) 1f else 0f
                player?.volume = vol
                startVideoSyncPcmLoop()
            }
        }
        _status.value = _status.value.copy(audioMode = mode)
    }

    private fun scheduleReconnect(url: String, reason: String) {
        val nextCount = _status.value.reconnectCount + 1
        val delayMs = min(10_000L, 1_000L * (1 shl min(nextCount, 3)))
        _status.value = _status.value.copy(
            stateText = "重连中($reason)",
            isPlaying = false,
            reconnectCount = nextCount
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            startNetworkStream(url)
        }
    }

    private fun ensureAudioTrack(): AudioTrack {
        audioTrack?.let { return it }
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, sampleRate / 10 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setSessionId(android.media.AudioManager.AUDIO_SESSION_ID_GENERATE)
            .build()
        track.play()
        audioTrack = track
        return track
    }

    private fun startMutePcmLoop() {
        pcmLoopJob = scope.launch(Dispatchers.IO) {
            val frame = ShortArray(960)
            while (isActive) {
                nativePcmSink?.invoke(frame, sampleRate, channels)
                delay(20)
            }
        }
    }

    private fun startReplaceAudioLoop(audioPath: String) {
        pcmLoopJob = scope.launch(Dispatchers.IO) {
            val file = File(audioPath)
            if (!file.exists()) {
                startMutePcmLoop()
                return@launch
            }
            val track = ensureAudioTrack()
            val frame = ShortArray(960)
            val byteBuf = ByteArray(frame.size * 2)

            while (isActive) {
                RandomAccessFile(file, "r").use { raf ->
                    if (file.extension.equals("wav", ignoreCase = true) && raf.length() > 44) {
                        raf.seek(44)
                    }
                    while (isActive) {
                        val read = raf.read(byteBuf)
                        if (read <= 0) break
                        val samples = read / 2
                        val bb = ByteBuffer.wrap(byteBuf, 0, read).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until samples) {
                            frame[i] = bb.short
                        }
                        if (EngineModeManager.state.value.playOriginalAudio) {
                            track.write(frame, 0, samples)
                        }
                        nativePcmSink?.invoke(frame, sampleRate, channels)
                    }
                }
            }
        }
    }

    private fun startVideoSyncPcmLoop() {
        pcmLoopJob = scope.launch(Dispatchers.IO) {
            val frame = ShortArray(960)
            while (isActive) {
                val playing = withContext(Dispatchers.Main) {
                    player?.isPlaying == true
                }
                if (playing) {
                    nativePcmSink?.invoke(frame, sampleRate, channels)
                }
                delay(20)
            }
        }
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }

    private fun releaseAudioTrack() {
        audioTrack?.runCatching {
            stop()
            release()
        }
        audioTrack = null
    }

    fun release() {
        stopStream()
        scope.cancel()
    }
}
