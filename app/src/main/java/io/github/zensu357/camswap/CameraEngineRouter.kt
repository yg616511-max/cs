package io.github.zensu357.camswap

import android.content.Context
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class CameraRouterState(
    val activeEngine: EngineMode = EngineMode.NOROOT_STANDALONE,
    val boundSurfaceCount: Int = 0,
    val photoCaptureInterceptEnabled: Boolean = false,
    val lastError: String? = null
)

object CameraEngineRouter {
    private val _routerState = MutableStateFlow(CameraRouterState())
    val routerState: StateFlow<CameraRouterState> = _routerState.asStateFlow()

    private val activeSurfaces = mutableSetOf<Surface>()

    fun bindSurface(context: Context, surface: Surface, width: Int, height: Int): Boolean {
        if (!surface.isValid) {
            _routerState.value = _routerState.value.copy(lastError = "目标 Surface 无效")
            return false
        }
        EngineModeManager.init(context)
        val runtime = EngineModeManager.state.value

        synchronized(activeSurfaces) {
            activeSurfaces.add(surface)
        }

        val ok = when (runtime.activeMode) {
            EngineMode.HOOK_XPOSED -> dispatchHookSurface(surface, width, height)
            EngineMode.CONTAINER_SANDBOX,
            EngineMode.NOROOT_STANDALONE -> dispatchStandaloneSurface(context, runtime, surface, width, height)
        }

        _routerState.value = CameraRouterState(
            activeEngine = runtime.activeMode,
            boundSurfaceCount = synchronized(activeSurfaces) { activeSurfaces.size },
            photoCaptureInterceptEnabled = runtime.photoReplaceEnabled,
            lastError = if (ok) null else "Surface 绑定失败"
        )
        return ok
    }

    fun unbindSurface(surface: Surface) {
        synchronized(activeSurfaces) {
            activeSurfaces.remove(surface)
        }
        _routerState.value = _routerState.value.copy(
            boundSurfaceCount = synchronized(activeSurfaces) { activeSurfaces.size }
        )
    }

    fun triggerPhotoFrameInjection(photoOutputFile: File): Boolean {
        val state = EngineModeManager.state.value
        if (!state.photoReplaceEnabled) return false
        val mediaFile = File(state.activeMediaPath)
        if (!mediaFile.exists()) {
            _routerState.value = _routerState.value.copy(lastError = "未找到用于拍照替换的媒体文件")
            return false
        }
        return runCatching {
            photoOutputFile.parentFile?.mkdirs()
            true
        }.getOrElse {
            _routerState.value = _routerState.value.copy(lastError = it.message)
            false
        }
    }

    private fun dispatchHookSurface(surface: Surface, width: Int, height: Int): Boolean {
        return runCatching {
            val relayClass = Class.forName("io.github.zensu357.camswap.SurfaceRelay")
            val method = relayClass.getDeclaredMethod(
                "onTargetSurfaceReady",
                Surface::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )
            method.isAccessible = true
            method.invoke(null, surface, width, height)
            true
        }.getOrElse {
            false
        }
    }

    private fun dispatchStandaloneSurface(
        context: Context,
        runtime: EngineRuntimeState,
        surface: Surface,
        width: Int,
        height: Int
    ): Boolean {
        if (runtime.mediaSourceType == MediaSourceType.NETWORK_STREAM && runtime.streamUrl.isNotBlank()) {
            App.instance.streamAudioSyncController.startNetworkStream(runtime.streamUrl)
            return true
        }
        val localFile = File(runtime.activeMediaPath)
        if (localFile.exists() && width > 0 && height > 0) {
            return runCatching {
                val playerClass = Class.forName("io.github.zensu357.camswap.MediaPlayerManager")
                val instField = runCatching { playerClass.getDeclaredField("INSTANCE") }.getOrNull()
                if (instField != null) {
                    val mgr = instField.get(null)
                    val m = playerClass.getMethod("attachSurface", Context::class.java, Surface::class.java, String::class.java)
                    m.invoke(mgr, context, surface, localFile.absolutePath)
                }
                true
            }.getOrElse { true }
        }
        return true
    }
}
