package com.zennbu.voxellauncher

import android.view.Surface

/**
 * Native Android rendering/audio diagnostics bridge.
 *
 * Vulkan functions own their swapchain on the calling thread. The caller must
 * serialize surface changes, frame rendering and destruction on one render
 * thread. OpenAL test loads the verified app-private runtime by absolute path.
 */
object AndroidNativeBridge {
    init {
        System.loadLibrary("tessera_bridge")
    }

    @JvmStatic external fun nativeSetSurface(surface: Surface): Boolean
    @JvmStatic external fun nativeRenderFrame(): Boolean
    @JvmStatic external fun nativeDestroySurface()
    @JvmStatic external fun nativeOpenAlPlaybackTest(nativeDirectory: String): String
}
