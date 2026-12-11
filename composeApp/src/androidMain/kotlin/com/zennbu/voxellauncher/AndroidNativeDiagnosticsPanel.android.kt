package com.zennbu.voxellauncher

import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun AndroidNativeDiagnosticsPanel() {
    val context = VoxelLauncherApplication.context
    val runtimeNativeDir = remember {
        File(context.filesDir, "lwjgl-runtime/3.4.3/native/arm64-v8a")
    }
    val scope = rememberCoroutineScope()
    var surfaceStatus by remember { mutableStateOf("Waiting for Android Surface…") }
    var audioStatus by remember { mutableStateOf("OpenAL playback test has not run.") }
    var audioBusy by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("NATIVE VULKAN SURFACE TEST", color = androidx.compose.ui.graphics.Color(0xFFD5A84F), fontSize = 12.sp)
        Text("This test clears a real Android Vulkan swapchain. It is a renderer-host smoke test, not Minecraft rendering.",
            color = androidx.compose.ui.graphics.Color(0xFF96918A), fontSize = 9.sp)
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(180.dp),
            factory = { viewContext ->
                SurfaceView(viewContext).apply {
                    val thread = HandlerThread("Voxel-Vulkan-Surface").apply { start() }
                    val handler = Handler(thread.looper)
                    var surfaceReady = false
                    var frameTask: Runnable? = null
                    var currentWidth = 0
                    var currentHeight = 0

                    fun stopFrames() {
                        frameTask?.let(handler::removeCallbacks)
                        frameTask = null
                        if (surfaceReady) {
                            runCatching { AndroidNativeBridge.nativeDestroySurface() }
                        }
                        surfaceReady = false
                    }

                    fun startFrames(holder: SurfaceHolder, width: Int, height: Int) {
                        if (!holder.surface.isValid || width <= 0 || height <= 0) return
                        currentWidth = width
                        currentHeight = height
                        handler.post {
                            stopFrames()
                            try {
                                surfaceReady = AndroidNativeBridge.nativeSetSurface(holder.surface)
                                surfaceStatus = if (surfaceReady) {
                                    "Vulkan Android Surface + swapchain initialized."
                                } else {
                                    "Vulkan surface/swapchain initialization failed."
                                }
                                if (surfaceReady) {
                                    val task = object : Runnable {
                                        override fun run() {
                                            if (!surfaceReady) return
                                            val rendered = runCatching {
                                                AndroidNativeBridge.nativeRenderFrame()
                                            }.getOrDefault(false)
                                            if (!rendered) {
                                                surfaceStatus = "Vulkan frame/present failed. Check device Vulkan support."
                                            }
                                            handler.postDelayed(this, 16L)
                                        }
                                    }
                                    frameTask = task
                                    handler.post(task)
                                }
                            } catch (error: Throwable) {
                                surfaceStatus = "Native Vulkan bridge unavailable: ${error.message ?: error.javaClass.simpleName}"
                            }
                        }
                    }

                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            val width = holder.surfaceFrame.width().coerceAtLeast(width)
                            val height = holder.surfaceFrame.height().coerceAtLeast(height)
                            startFrames(holder, width, height)
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            if (width != currentWidth || height != currentHeight || !surfaceReady) {
                                startFrames(holder, width, height)
                            }
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            handler.post {
                                stopFrames()
                                surfaceStatus = "Vulkan Surface released."
                            }
                        }
                    })
                    addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: android.view.View) = Unit
                        override fun onViewDetachedFromWindow(v: android.view.View) {
                            handler.post {
                                stopFrames()
                                thread.quitSafely()
                            }
                        }
                    })
                }
            }
        )
        Text(surfaceStatus, color = androidx.compose.ui.graphics.Color(0xFFF4F1EA), fontSize = 9.sp)
        Button(
            enabled = File(runtimeNativeDir, "libSDL3.so").isFile,
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(context, VoxelGameActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.onFailure { surfaceStatus = "SDL host could not start: ${it.message}" }
            }
        ) {
            Text("OPEN SDL3 + VULKAN HOST TEST")
        }
        Button(
            enabled = !audioBusy && runtimeNativeDir.isDirectory && File(runtimeNativeDir, "libopenal.so").isFile,
            onClick = {
                audioBusy = true
                audioStatus = "Opening Android OpenAL device and playing test tone…"
                scope.launch {
                    try {
                        audioStatus = withContext(Dispatchers.IO) {
                            AndroidNativeBridge.nativeOpenAlPlaybackTest(runtimeNativeDir.absolutePath)
                        }
                    } catch (error: Throwable) {
                        audioStatus = "OpenAL test failed: ${error.message ?: error.javaClass.simpleName}"
                    } finally {
                        audioBusy = false
                    }
                }
            }
        ) {
            Text(if (audioBusy) "TESTING AUDIO…" else "TEST REAL OPENAL AUDIO")
        }
        Text(audioStatus, color = androidx.compose.ui.graphics.Color(0xFFF4F1EA), fontSize = 9.sp)
        if (!runtimeNativeDir.isDirectory) {
            Text("Install the LWJGL runtime first to enable the OpenAL test.",
                color = androidx.compose.ui.graphics.Color(0xFF96918A), fontSize = 9.sp)
        }
    }
}
