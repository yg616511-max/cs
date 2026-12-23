package io.github.zensu357.camswap

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

enum class EngineMode(val label: String, val badge: String) {
    NOROOT_STANDALONE("免 Root 独立引擎", "STANDALONE"),
    CONTAINER_SANDBOX("容器/重打包模式", "CONTAINER"),
    HOOK_XPOSED("Xposed / API 101 Hook", "HOOK")
}

enum class MediaSourceType(val code: String, val label: String) {
    LOCAL_FILE("local", "本地文件"),
    NETWORK_STREAM("stream", "网络流")
}

enum class AudioHookMode(val code: String, val label: String, val desc: String) {
    MUTE("mute", "静音模式", "输出静音 PCM 数据，目标无法听到任何声音"),
    REPLACE("replace", "音频替换", "注入自定义音频文件（默认 DCIM/Camera1/Mic.mp3）"),
    VIDEO_SYNC("sync", "视频同步", "跟随当前替换视频或网络流的原声音轨输出")
}

data class EngineRuntimeState(
    val activeMode: EngineMode = EngineMode.NOROOT_STANDALONE,
    val hookFrameworkDetected: Boolean = false,
    val hookActiveInCurrentProcess: Boolean = false,
    val autoSwitchEnabled: Boolean = true,
    val mediaSourceType: MediaSourceType = MediaSourceType.LOCAL_FILE,
    val streamUrl: String = "",
    val activeMediaPath: String = "",
    val audioHookEnabled: Boolean = true,
    val audioHookMode: AudioHookMode = AudioHookMode.VIDEO_SYNC,
    val customAudioPath: String = "/storage/emulated/0/DCIM/Camera1/Mic.mp3",
    val photoReplaceEnabled: Boolean = false,
    val notificationControlEnabled: Boolean = true,
    val playOriginalAudio: Boolean = true,
    val randomPlayback: Boolean = false,
    val forcePrivateDir: Boolean = false,
    val disableToast: Boolean = false,
    val versionName: String = "3.0.0-pro",
    val buildTime: String = "2026-12-23"
)

object EngineModeManager {
    private const val PREFS_NAME = "camswap_pro_engine_prefs"
    private const val KEY_AUTO_SWITCH = "auto_switch_enabled"
    private const val KEY_MANUAL_MODE = "manual_engine_mode"
    private const val KEY_MEDIA_SOURCE_TYPE = "media_source_type"
    private const val KEY_STREAM_URL = "stream_url"
    private const val KEY_ACTIVE_MEDIA = "active_media_path"
    private const val KEY_AUDIO_HOOK_ENABLED = "audio_hook_enabled"
    private const val KEY_AUDIO_MODE = "audio_hook_mode"
    private const val KEY_CUSTOM_AUDIO = "custom_audio_path"
    private const val KEY_PHOTO_REPLACE = "photo_replace_enabled"
    private const val KEY_NOTIF_CTRL = "notification_control_enabled"
    private const val KEY_PLAY_AUDIO = "play_original_audio"
    private const val KEY_RANDOM_PLAY = "random_playback"
    private const val KEY_FORCE_PRIVATE = "force_private_dir"
    private const val KEY_DISABLE_TOAST = "disable_toast"

    private val _state = MutableStateFlow(EngineRuntimeState())
    val state: StateFlow<EngineRuntimeState> = _state.asStateFlow()

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        val appCtx = context.applicationContext
        prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        refreshEnvironment(appCtx)
    }

    fun refreshEnvironment(context: Context) {
        val hookActive = detectHookActiveInProcess()
        val frameworkDetected = detectHookFrameworkInstalled(context)
        val containerDetected = detectContainerSandbox(context)
        val autoSwitch = prefs.getBoolean(KEY_AUTO_SWITCH, true)

        val resolvedMode = if (autoSwitch) {
            when {
                hookActive -> EngineMode.HOOK_XPOSED
                containerDetected -> EngineMode.CONTAINER_SANDBOX
                else -> EngineMode.NOROOT_STANDALONE
            }
        } else {
            val saved = prefs.getString(KEY_MANUAL_MODE, EngineMode.NOROOT_STANDALONE.name)
            runCatching { EngineMode.valueOf(saved ?: "") }
                .getOrDefault(EngineMode.NOROOT_STANDALONE)
        }

        val mediaType = MediaSourceType.entries.firstOrNull {
            it.code == prefs.getString(KEY_MEDIA_SOURCE_TYPE, MediaSourceType.LOCAL_FILE.code)
        } ?: MediaSourceType.LOCAL_FILE

        val audioMode = AudioHookMode.entries.firstOrNull {
            it.code == prefs.getString(KEY_AUDIO_MODE, AudioHookMode.VIDEO_SYNC.code)
        } ?: AudioHookMode.VIDEO_SYNC

        _state.value = EngineRuntimeState(
            activeMode = resolvedMode,
            hookFrameworkDetected = frameworkDetected,
            hookActiveInCurrentProcess = hookActive,
            autoSwitchEnabled = autoSwitch,
            mediaSourceType = mediaType,
            streamUrl = prefs.getString(KEY_STREAM_URL, "").orEmpty(),
            activeMediaPath = prefs.getString(KEY_ACTIVE_MEDIA, "").orEmpty(),
            audioHookEnabled = prefs.getBoolean(KEY_AUDIO_HOOK_ENABLED, true),
            audioHookMode = audioMode,
            customAudioPath = prefs.getString(
                KEY_CUSTOM_AUDIO,
                "/storage/emulated/0/DCIM/Camera1/Mic.mp3"
            ).orEmpty(),
            photoReplaceEnabled = prefs.getBoolean(KEY_PHOTO_REPLACE, false),
            notificationControlEnabled = prefs.getBoolean(KEY_NOTIF_CTRL, true),
            playOriginalAudio = prefs.getBoolean(KEY_PLAY_AUDIO, true),
            randomPlayback = prefs.getBoolean(KEY_RANDOM_PLAY, false),
            forcePrivateDir = prefs.getBoolean(KEY_FORCE_PRIVATE, false),
            disableToast = prefs.getBoolean(KEY_DISABLE_TOAST, false)
        )
    }

    fun setAutoSwitch(context: Context, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SWITCH, enabled).apply()
        refreshEnvironment(context)
    }

    fun switchModeManually(context: Context, mode: EngineMode) {
        prefs.edit()
            .putBoolean(KEY_AUTO_SWITCH, false)
            .putString(KEY_MANUAL_MODE, mode.name)
            .apply()
        refreshEnvironment(context)
    }

    fun setMediaSourceType(type: MediaSourceType) {
        prefs.edit().putString(KEY_MEDIA_SOURCE_TYPE, type.code).apply()
        _state.value = _state.value.copy(mediaSourceType = type)
    }

    fun setStreamUrl(url: String) {
        val trimmed = url.trim()
        prefs.edit().putString(KEY_STREAM_URL, trimmed).apply()
        _state.value = _state.value.copy(streamUrl = trimmed)
    }

    fun setAudioHookEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUDIO_HOOK_ENABLED, enabled).apply()
        _state.value = _state.value.copy(audioHookEnabled = enabled)
    }

    fun setAudioHookMode(mode: AudioHookMode) {
        prefs.edit().putString(KEY_AUDIO_MODE, mode.code).apply()
        _state.value = _state.value.copy(audioHookMode = mode)
    }

    fun updateToggle(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        _state.value = when (key) {
            KEY_PHOTO_REPLACE -> _state.value.copy(photoReplaceEnabled = value)
            KEY_NOTIF_CTRL -> _state.value.copy(notificationControlEnabled = value)
            KEY_PLAY_AUDIO -> _state.value.copy(playOriginalAudio = value)
            KEY_RANDOM_PLAY -> _state.value.copy(randomPlayback = value)
            KEY_FORCE_PRIVATE -> _state.value.copy(forcePrivateDir = value)
            KEY_DISABLE_TOAST -> _state.value.copy(disableToast = value)
            else -> _state.value
        }
    }

    fun toggleKeys() = object {
        val photoReplace = KEY_PHOTO_REPLACE
        val notifCtrl = KEY_NOTIF_CTRL
        val playAudio = KEY_PLAY_AUDIO
        val randomPlay = KEY_RANDOM_PLAY
        val forcePrivate = KEY_FORCE_PRIVATE
        val disableToast = KEY_DISABLE_TOAST
    }

    private fun detectHookActiveInProcess(): Boolean {
        val stackMarkers = listOf(
            "de.robv.android.xposed",
            "org.lsposed",
            "io.github.libxposed",
            "edxposed"
        )
        val inStack = Thread.currentThread().stackTrace.any { el ->
            stackMarkers.any { marker -> el.className.contains(marker, ignoreCase = true) }
        }
        val bridgeProp = runCatching {
            System.getProperty("camswap.hook.active") == "1"
        }.getOrDefault(false)
        return inStack || bridgeProp
    }

    private fun detectHookFrameworkInstalled(context: Context): Boolean {
        val pkgs = listOf(
            "org.lsposed.manager",
            "io.github.lsposed.manager",
            "com.solohsu.android.edxp.manager",
            "de.robv.android.xposed.installer"
        )
        val pm = context.packageManager
        val pkgHit = pkgs.any { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
        }
        val moduleProp = File("/data/adb/modules").exists()
        return pkgHit || moduleProp
    }

    private fun detectContainerSandbox(context: Context): Boolean {
        val dataDir = context.applicationInfo.dataDir.orEmpty()
        val markers = listOf("virtual", "sandbox", "dual", "parallel", "lspatch", "clone")
        return markers.any { dataDir.contains(it, ignoreCase = true) }
    }
}
