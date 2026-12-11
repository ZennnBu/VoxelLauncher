package com.zennbu.voxellauncher

import android.view.Surface

/**
 * Android Surface and input transport for the future Minecraft GLFW backend.
 * Events are queued natively; a GLFW adapter still needs to drain and translate
 * this queue into GLFW window/input callbacks.
 */
object AndroidGameNativeBridge {
    init {
        System.loadLibrary("tessera_bridge")
    }

    @JvmStatic private external fun nativeAttachSurface(surface: Surface): Boolean
    @JvmStatic private external fun nativeDetachSurface()
    @JvmStatic private external fun nativeSurfaceSize(): IntArray
    @JvmStatic private external fun nativeQueuePointer(action: Int, x: Float, y: Float, pointerId: Int, button: Int)
    @JvmStatic private external fun nativeQueueKey(keyCode: Int, action: Int, unicodeChar: Int)
    @JvmStatic private external fun nativeQueueScroll(horizontal: Float, vertical: Float)
    @JvmStatic private external fun nativePollInputEvent(): LongArray?

    fun attach(surface: Surface): Boolean = nativeAttachSurface(surface)
    fun detach() = nativeDetachSurface()
    fun surfaceSize(): Pair<Int, Int> {
        val size = nativeSurfaceSize()
        return (size.getOrElse(0) { 0 }) to (size.getOrElse(1) { 0 })
    }

    fun pointer(action: Int, x: Float, y: Float, pointerId: Int, button: Int = 0) =
        nativeQueuePointer(action, x, y, pointerId, button)

    fun key(keyCode: Int, action: Int, unicodeChar: Int) =
        nativeQueueKey(keyCode, action, unicodeChar)

    fun scroll(horizontal: Float, vertical: Float) =
        nativeQueueScroll(horizontal, vertical)

    /**
     * Returns [type, a, b, c, xMilli, yMilli].
     * type: 1=pointer, 2=key, 3=scroll. Null means the queue is empty.
     */
    fun pollInputEvent(): LongArray? = nativePollInputEvent()
}
