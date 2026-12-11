package com.zennbu.voxellauncher

import android.opengl.EGL14
import android.opengl.GLES20
import android.view.Surface
import android.view.SurfaceHolder
import android.os.Handler
import android.os.HandlerThread
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns EGL exclusively on a dedicated HandlerThread.
 * The frame callback must issue rendering commands only; this class does not
 * provide a GLFW queue, LWJGL renderer, or Minecraft game loop.
 */
class AndroidEglRenderController(
    private val onReady: (AndroidEglSessionInfo) -> Unit = {},
    private val onFrame: (AndroidEglSurfaceSession, Int, Int) -> Unit,
    private val onFailure: (String) -> Unit = {}
) : AutoCloseable {
    private val thread = HandlerThread("Voxel-EGL-Render").apply { start() }
    private val handler = Handler(thread.looper)
    private val running = AtomicBoolean(false)
    @Volatile private var closed = false
    private var surface: Surface? = null
    private var session: AndroidEglSurfaceSession? = null
    private var width = 0
    private var height = 0
    private var framePosted = false

    fun surfaceAvailable(holder: SurfaceHolder, width: Int, height: Int) {
        val nativeSurface = holder.surface
        handler.post {
            if (closed || !nativeSurface.isValid) return@post
            this.surface = nativeSurface
            this.width = width.coerceAtLeast(1)
            this.height = height.coerceAtLeast(1)
            createOrRecover()
        }
    }

    fun surfaceResized(width: Int, height: Int) {
        handler.post {
            if (closed) return@post
            this.width = width.coerceAtLeast(1)
            this.height = height.coerceAtLeast(1)
            session?.let {
                try {
                    it.makeCurrent()
                    GLES20.glViewport(0, 0, this.width, this.height)
                } catch (error: Exception) {
                    recoverAfterFailure(error.message ?: "EGL resize failed")
                }
            }
        }
    }

    fun surfaceUnavailable() {
        handler.post {
            running.set(false)
            framePosted = false
            session?.close()
            session = null
            surface = null
        }
    }

    private fun createOrRecover() {
        val nativeSurface = surface ?: return
        if (!nativeSurface.isValid) return
        try {
            session?.close()
            val next = AndroidEglSurfaceSession()
            val info = next.create(nativeSurface)
            session = next
            next.makeCurrent()
            GLES20.glViewport(0, 0, width, height)
            running.set(true)
            onReady(info)
            scheduleFrame()
        } catch (error: Exception) {
            running.set(false)
            session?.close()
            session = null
            onFailure(error.message ?: "Unable to initialize Android EGL.")
        }
    }

    private fun scheduleFrame() {
        if (!running.get() || closed || framePosted) return
        framePosted = true
        handler.postDelayed({
            framePosted = false
            renderFrame()
        }, 16L)
    }

    private fun renderFrame() {
        if (!running.get() || closed) return
        val active = session ?: return
        try {
            active.makeCurrent()
            onFrame(active, width, height)
            if (!active.swapBuffers()) {
                val eglError = EGL14.eglGetError()
                if (eglError == EGL14.EGL_CONTEXT_LOST) {
                    recoverAfterFailure("EGL context lost; recreating context.")
                } else {
                    recoverAfterFailure("EGL buffer swap failed: 0x${eglError.toString(16)}")
                }
                return
            }
        } catch (error: Exception) {
            recoverAfterFailure(error.message ?: "Render frame failed.")
            return
        }
        scheduleFrame()
    }

    private fun recoverAfterFailure(reason: String) {
        running.set(false)
        session?.close()
        session = null
        val currentSurface = surface
        if (currentSurface?.isValid == true && !closed) {
            onFailure(reason)
            createOrRecover()
        } else {
            onFailure(reason)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        running.set(false)
        handler.post {
            session?.close()
            session = null
            surface = null
            thread.quitSafely()
        }
    }
}
