package com.zennbu.voxellauncher

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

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
    val graphicsStatus: String,
    val gpuRenderer: String,
    val openGlVersion: String,
    val vulkanAvailable: Boolean
)

expect fun readLauncherDeviceDiagnostics(): LauncherDeviceDiagnostics


data class AndroidLaunchPreflight(
    val ready: Boolean,
    val blockers: List<String>,
    val warnings: List<String>
)

fun evaluateAndroidLaunchPreflight(
    diagnostics: LauncherDeviceDiagnostics,
    requiredJavaMajor: Int?,
    estimatedInstallBytes: Long,
    minimumFreeStorageBytes: Long = 1_500_000_000L
): AndroidLaunchPreflight {
    val blockers = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    if (!diagnostics.isAndroid) blockers += "This preflight is only for Android devices."
    if (diagnostics.primaryArchitecture !in setOf("aarch64", "arm64-v8a")) {
        blockers += "Only 64-bit ARM Android is currently targeted by the planned runtime integration."
    }
    if (diagnostics.apiLevel == null || diagnostics.apiLevel < 26) blockers += "Android API 26 or newer is required."
    if (requiredJavaMajor == null) warnings += "Minecraft Java requirement has not been resolved yet."
    if (!diagnostics.vulkanAvailable) warnings += "Vulkan feature is not reported by Android; Vulkan-based renderers cannot be selected safely."
    if (diagnostics.openGlVersion.isBlank() || diagnostics.openGlVersion == "Unavailable") {
        warnings += "OpenGL capability could not be queried."
    }
    val required = maxOf(minimumFreeStorageBytes, estimatedInstallBytes.coerceAtLeast(0L))
    val free = diagnostics.freeStorageMb * 1024L * 1024L
    if (free < required) blockers += "Insufficient free storage: need at least ${required / (1024L * 1024L)} MB, have ${diagnostics.freeStorageMb} MB."
    if (!diagnostics.javaLaunchSupported) blockers += "Android Java runtime and game-process integration are not installed."
    return AndroidLaunchPreflight(blockers.isEmpty(), blockers, warnings)
}


/**
 * Mojang desktop native archives are not Android NDK libraries.
 * An ABI match alone never makes a Linux .so compatible with Android.
 */
fun isNativeLibraryCompatibleWithPlatform(platform: LauncherPlatform, classifier: String): Boolean {
    if (classifier.isBlank() || platform.isAndroid) return false
    val value = classifier.lowercase()
    val archMatches = when (platform.architecture.lowercase()) {
        "aarch64", "arm64-v8a" -> value.contains("arm64") || value.contains("aarch64")
        "x86_64", "amd64" -> value.contains("64")
        "x86", "i386", "i686" -> value.contains("32") || value.contains("x86")
        else -> value.contains(platform.architecture.lowercase())
    }
    val osMatches = when (platform.targetOs) {
        MinecraftTargetOs.WINDOWS -> value.contains("windows") || value.contains("win")
        MinecraftTargetOs.OSX -> value.contains("osx") || value.contains("mac")
        MinecraftTargetOs.LINUX -> value.contains("linux")
    }
    return archMatches && osMatches
}

@Composable
expect fun AndroidRuntimeManagerPanel(modifier: Modifier = Modifier)

@Composable
expect fun AndroidCrashDiagnosticsPanel(modifier: Modifier = Modifier)
