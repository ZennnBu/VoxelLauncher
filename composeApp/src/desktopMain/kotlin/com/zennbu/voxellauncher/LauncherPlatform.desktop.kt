package com.zennbu.voxellauncher

actual fun detectLauncherPlatform(): LauncherPlatform {
    val os = System.getProperty("os.name", "").lowercase()
    val arch = System.getProperty("os.arch", "unknown").lowercase()
    val target = when {
        os.contains("win") -> MinecraftTargetOs.WINDOWS
        os.contains("mac") || os.contains("darwin") -> MinecraftTargetOs.OSX
        else -> MinecraftTargetOs.LINUX
    }
    val normalizedArch = when (arch) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        "x86", "i386", "i686" -> "x86"
        else -> arch
    }
    return LauncherPlatform(target, normalizedArch, "${target.ruleName} / $normalizedArch")
}
