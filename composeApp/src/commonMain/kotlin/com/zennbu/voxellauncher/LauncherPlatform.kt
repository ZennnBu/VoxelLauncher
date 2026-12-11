package com.zennbu.voxellauncher

data class LauncherPlatform(
    val targetOs: MinecraftTargetOs,
    val architecture: String,
    val displayName: String,
    val isAndroid: Boolean = false
)

expect fun detectLauncherPlatform(): LauncherPlatform
