package com.zennbu.voxellauncher

data class LauncherPlatform(
    val targetOs: MinecraftTargetOs,
    val architecture: String,
    val displayName: String,
    val isAndroid: Boolean = false
)

expect fun detectLauncherPlatform(): LauncherPlatform

data class LauncherDeviceDiagnostics(
    val isAndroid: Boolean,
    val device: String,
    val operatingSystem: String,
    val apiLevel: Int?,
    val supportedAbis: List<String>,
    val primaryArchitecture: String,
    val totalMemoryMb: Long,
    val availableMemoryMb: Long,
    val freeStorageMb: Long,
    val appDataDirectory: String,
    val javaLaunchSupported: Boolean,
    val graphicsStatus: String
)

expect fun readLauncherDeviceDiagnostics(): LauncherDeviceDiagnostics
