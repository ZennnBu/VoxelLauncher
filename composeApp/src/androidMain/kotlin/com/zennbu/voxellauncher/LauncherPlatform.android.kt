package com.zennbu.voxellauncher

import android.os.Build

actual fun detectLauncherPlatform(): LauncherPlatform {
    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    val architecture = when {
        abi.contains("arm64", ignoreCase = true) || abi == "aarch64" -> "aarch64"
        abi.contains("x86_64", ignoreCase = true) -> "x86_64"
        abi.contains("x86", ignoreCase = true) -> "x86"
        abi.contains("armeabi", ignoreCase = true) || abi.contains("arm", ignoreCase = true) -> "arm"
        else -> abi.ifBlank { "unknown" }
    }
    return LauncherPlatform(
        targetOs = MinecraftTargetOs.LINUX,
        architecture = architecture,
        displayName = "Android / Linux ($architecture)",
        isAndroid = true
    )
}
