package com.zennbu.voxellauncher

import android.app.ActivityManager
import android.os.Build
import android.os.StatFs
import java.io.File

actual fun readLauncherDeviceDiagnostics(): LauncherDeviceDiagnostics {
    val context = VoxelLauncherApplication.context
    val memoryManager = context.getSystemService(ActivityManager::class.java)
    val memory = ActivityManager.MemoryInfo()
    memoryManager.getMemoryInfo(memory)
    val storage = StatFs(context.filesDir.absolutePath)
    val abis = Build.SUPPORTED_ABIS.toList()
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
        graphicsStatus = "Renderer drivers are not integrated; selection is currently a saved preference."
    )
}
