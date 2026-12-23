package io.github.zensu357.camswap

import android.app.Application
import android.util.Log

class App : Application() {

    lateinit var streamAudioSyncController: StreamAudioSyncController
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this

        EngineModeManager.init(this)

        streamAudioSyncController = StreamAudioSyncController(
            context = this,
            nativePcmSink = { pcm, sampleRate, channels ->
                // 预留桥接至 NativeAudioHook / pcm_bridge.cpp 环形缓冲区
                runCatching {
                    val clazz = Class.forName("io.github.zensu357.camswap.NativeAudioHook")
                    val method = clazz.getMethod(
                        "pushExternalPcm",
                        ShortArray::class.java,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType
                    )
                    method.invoke(null, pcm, sampleRate, channels)
                }.onFailure {
                    // 未加载 NativeAudioHook 时静默回退，避免免 Root 独立模式报错
                    if (EngineModeManager.state.value.activeMode == EngineMode.HOOK_XPOSED) {
                        Log.d(TAG, "NativeAudioHook bridge not bound yet: sr=$sampleRate ch=$channels")
                    }
                }
            }
        )
    }

    override fun onTerminate() {
        if (::streamAudioSyncController.isInitialized) {
            streamAudioSyncController.release()
        }
        super.onTerminate()
    }

    companion object {
        private const val TAG = "CamSwapProApp"
        lateinit var instance: App
            private set
    }
}
