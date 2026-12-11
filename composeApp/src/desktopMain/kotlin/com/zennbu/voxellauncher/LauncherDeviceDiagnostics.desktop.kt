package com.zennbu.voxellauncher

import java.io.File

actual fun readLauncherDeviceDiagnostics(): LauncherDeviceDiagnostics {
    val runtime = Runtime.getRuntime()
    val directory = File(defaultMinecraftDirectory()).absoluteFile
    val root = directory.rootFileOrSelf()
    val os = System.getProperty("os.name", "Desktop")
    val architecture = detectLauncherPlatform().architecture
    return LauncherDeviceDiagnostics(
        isAndroid = false,
        device = System.getProperty("os.arch", "Desktop"),
        operatingSystem = os,
        apiLevel = null,
        supportedAbis = listOf(architecture),
        primaryArchitecture = architecture,
        totalMemoryMb = runtime.maxMemory() / (1024L * 1024L),
        availableMemoryMb = (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())) / (1024L * 1024L),
        freeStorageMb = root.usableSpace / (1024L * 1024L),
        appDataDirectory = directory.absolutePath,
        javaLaunchSupported = true,
        graphicsStatus = "Desktop renderer is provided by the installed graphics stack.",
        gpuRenderer = "Use system graphics diagnostics",
        openGlVersion = "Provided by desktop graphics stack",
        vulkanAvailable = false
    )
}

private fun File.rootFileOrSelf(): File = generateSequence(this) { it.parentFile }.last()
