package com.zennbu.voxellauncher

import android.app.ActivityManager
import android.os.Build
import android.os.StatFs
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.GLES20
import java.io.File

actual fun readLauncherDeviceDiagnostics(): LauncherDeviceDiagnostics {
    val context = VoxelLauncherApplication.context
    val memoryManager = context.getSystemService(ActivityManager::class.java)
    val memory = ActivityManager.MemoryInfo()
    memoryManager.getMemoryInfo(memory)
    val storage = StatFs(context.filesDir.absolutePath)
    val abis = Build.SUPPORTED_ABIS.toList()
    val vulkan = context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
    val glInfo = runCatching {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val versions = IntArray(2)
        check(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, versions, 0, versions, 1))
        val configAttributes = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 4, EGL14.EGL_NONE)
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, 1, count, 0) && count[0] > 0)
        val contextHandle = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(contextHandle != EGL14.EGL_NO_CONTEXT && surface != EGL14.EGL_NO_SURFACE)
        check(EGL14.eglMakeCurrent(display, surface, surface, contextHandle))
        val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown GPU"
        val version = GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown OpenGL"
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, contextHandle)
        EGL14.eglTerminate(display)
        renderer to version
    }.getOrElse { "Unavailable" to "Unavailable" }
    val architecture = detectLauncherPlatform().architecture
    return LauncherDeviceDiagnostics(
        isAndroid = true,
        device = listOf(Build.MANUFACTURER, Build.MODEL).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "Android device" },
        operatingSystem = "Android ${Build.VERSION.RELEASE}",
        apiLevel = Build.VERSION.SDK_INT,
        supportedAbis = abis,
        primaryArchitecture = architecture,
        totalMemoryMb = memory.totalMem / (1024L * 1024L),
        availableMemoryMb = memory.availMem / (1024L * 1024L),
        freeStorageMb = (storage.availableBytes / (1024L * 1024L)).coerceAtLeast(0L),
        appDataDirectory = context.filesDir.absolutePath,
        javaLaunchSupported = false,
        graphicsStatus = "Renderer drivers are not integrated; selection is currently a saved preference.",
        gpuRenderer = glInfo.first,
        openGlVersion = glInfo.second,
        vulkanAvailable = vulkan
    )
}
