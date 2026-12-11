package com.zennbu.voxellauncher

import android.opengl.GLES20

data class AndroidGlCapabilities(
    val vendor: String,
    val renderer: String,
    val version: String,
    val maxTextureSize: Int,
    val maxRenderbufferSize: Int,
    val maxViewportWidth: Int,
    val maxViewportHeight: Int,
    val extensions: Set<String>
)

/** Must be called on the EGL render thread while the Voxel EGL context is current. */
fun readAndroidGlCapabilities(): AndroidGlCapabilities {
    fun integer(parameter: Int): Int {
        val value = IntArray(1)
        GLES20.glGetIntegerv(parameter, value, 0)
        return value[0]
    }
    val viewport = IntArray(2)
    GLES20.glGetIntegerv(GLES20.GL_MAX_VIEWPORT_DIMS, viewport, 0)
    val extensionString = GLES20.glGetString(GLES20.GL_EXTENSIONS).orEmpty()
    return AndroidGlCapabilities(
        vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty(),
        renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty(),
        version = GLES20.glGetString(GLES20.GL_VERSION).orEmpty(),
        maxTextureSize = integer(GLES20.GL_MAX_TEXTURE_SIZE),
        maxRenderbufferSize = integer(GLES20.GL_MAX_RENDERBUFFER_SIZE),
        maxViewportWidth = viewport[0],
        maxViewportHeight = viewport[1],
        extensions = extensionString.split(' ').filter(String::isNotBlank).toSet()
    )
}
