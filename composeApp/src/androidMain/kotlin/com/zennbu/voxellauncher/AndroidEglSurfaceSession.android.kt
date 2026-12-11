package com.zennbu.voxellauncher

import android.view.Surface
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface

data class AndroidEglSessionInfo(
    val glVersion: Int,
    val vendor: String?,
    val renderer: String?,
    val versionString: String?
)

/**
 * Creates a real EGL window surface for an Android Surface. Call all methods
 * from one dedicated render thread. This creates an ES context only; it does
 * not implement GLFW, LWJGL, Minecraft rendering, or a graphics translation layer.
 */
class AndroidEglSurfaceSession : AutoCloseable {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var config: EGLConfig? = null
    private var selectedVersion: Int = 0

    val isReady: Boolean
        get() = display != EGL14.EGL_NO_DISPLAY &&
            context != EGL14.EGL_NO_CONTEXT &&
            windowSurface != EGL14.EGL_NO_SURFACE

    fun create(surface: Surface, preferEs3: Boolean = true): AndroidEglSessionInfo {
        check(!isReady) { "EGL session is already initialized." }
        require(surface.isValid) { "Android game surface is not valid." }

        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { eglFailure("eglGetDisplay") }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(display, versions, 0, versions, 1)) { eglFailure("eglInitialize") }

        val candidates = if (preferEs3) listOf(3, 2) else listOf(2)
        var lastFailure = "No compatible EGL configuration."
        for (version in candidates) {
            val renderable = if (version == 3) EGL_OPENGL_ES3_BIT_KHR else EGL14.EGL_OPENGL_ES2_BIT
            val attributes = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RENDERABLE_TYPE, renderable,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 16,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) ||
                count[0] == 0 || configs[0] == null) {
                lastFailure = eglFailure("eglChooseConfig ES$version")
                continue
            }
            val candidateConfig = configs[0]!!
            val candidateContext = EGL14.eglCreateContext(
                display, candidateConfig, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, version, EGL14.EGL_NONE), 0
            )
            if (candidateContext == EGL14.EGL_NO_CONTEXT) {
                lastFailure = eglFailure("eglCreateContext ES$version")
                continue
            }
            val candidateSurface = EGL14.eglCreateWindowSurface(
                display, candidateConfig, surface,
                intArrayOf(EGL14.EGL_NONE), 0
            )
            if (candidateSurface == EGL14.EGL_NO_SURFACE) {
                lastFailure = eglFailure("eglCreateWindowSurface ES$version")
                EGL14.eglDestroyContext(display, candidateContext)
                continue
            }
            if (!EGL14.eglMakeCurrent(display, candidateSurface, candidateSurface, candidateContext)) {
                lastFailure = eglFailure("eglMakeCurrent ES$version")
                EGL14.eglDestroySurface(display, candidateSurface)
                EGL14.eglDestroyContext(display, candidateContext)
                continue
            }
            config = candidateConfig
            context = candidateContext
            windowSurface = candidateSurface
            selectedVersion = version
            return AndroidEglSessionInfo(
                glVersion = version,
                vendor = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_VENDOR),
                renderer = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER),
                versionString = android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_VERSION)
            )
        }
        close()
        error(lastFailure)
    }

    fun makeCurrent() {
        check(isReady) { "EGL session has not been initialized." }
        check(EGL14.eglMakeCurrent(display, windowSurface, windowSurface, context)) {
            eglFailure("eglMakeCurrent")
        }
    }

    fun swapBuffers(): Boolean {
        check(isReady) { "EGL session has not been initialized." }
        return EGL14.eglSwapBuffers(display, windowSurface)
    }

    fun glVersion(): Int = selectedVersion

    override fun close() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (windowSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, windowSurface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
        }
        windowSurface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
        config = null
        selectedVersion = 0
    }

    private fun eglFailure(operation: String): String {
        val code = EGL14.eglGetError()
        return "$operation failed (EGL error 0x${code.toString(16)})."
    }

    private companion object {
        const val EGL_OPENGL_ES3_BIT_KHR = 0x0040
    }
}
