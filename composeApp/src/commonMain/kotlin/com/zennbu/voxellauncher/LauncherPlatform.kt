package com.zennbu.voxellauncher

data class LauncherPlatform(
    val targetOs: MinecraftTargetOs,
    val architecture: String,
    val displayName: String
)

expect fun detectLauncherPlatform(): LauncherPlatform
