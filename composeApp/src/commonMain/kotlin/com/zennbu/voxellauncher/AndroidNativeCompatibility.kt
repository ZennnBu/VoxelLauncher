package com.zennbu.voxellauncher

enum class AndroidNativeRole {
    JVM,
    LWJGL,
    GLFW,
    OPENAL,
    GRAPHICS_TRANSLATION,
    OTHER
}

data class AndroidNativeArtifact(
    val component: String,
    val version: String,
    val abi: String,
    val role: AndroidNativeRole,
    val libraryNames: List<String>,
    val sourceUrl: String?,
    val sha256: String?,
    val packaged: Boolean
)

data class NativeCompatibilityReport(
    val compatible: Boolean,
    val missingComponents: List<String>,
    val rejectedComponents: List<String>,
    val notes: List<String>
)

fun normalizeAndroidAbi(abi: String): String = when (abi.lowercase()) {
    "arm64-v8a", "aarch64", "arm64" -> "arm64-v8a"
    "armeabi-v7a", "arm" -> "armeabi-v7a"
    "x86_64", "amd64" -> "x86_64"
    "x86", "i686" -> "x86"
    else -> abi.lowercase()
}

fun assessAndroidNativeArtifacts(
    artifacts: List<AndroidNativeArtifact>,
    deviceAbi: String
): NativeCompatibilityReport {
    val normalizedAbi = normalizeAndroidAbi(deviceAbi)
    val missing = mutableListOf<String>()
    val rejected = mutableListOf<String>()
    val notes = mutableListOf<String>()
    artifacts.forEach { artifact ->
        if (normalizeAndroidAbi(artifact.abi) != normalizedAbi) {
            rejected += "${artifact.component}: ABI ${artifact.abi} does not match ${normalizedAbi}."
        } else if (!artifact.packaged) {
            missing += artifact.component
        } else if (artifact.sourceUrl.isNullOrBlank() || !artifact.sourceUrl.startsWith("https://")) {
            rejected += "${artifact.component}: no trusted HTTPS source recorded."
        } else if (artifact.sha256.isNullOrBlank() || !artifact.sha256.matches(Regex("^[a-fA-F0-9]{64}$"))) {
            rejected += "${artifact.component}: missing verified SHA-256."
        }
    }
    if (artifacts.none { it.role == AndroidNativeRole.JVM && it.packaged && normalizeAndroidAbi(it.abi) == normalizedAbi }) {
        missing += "Android JVM"
    }
    if (artifacts.none { it.role == AndroidNativeRole.LWJGL && it.packaged && normalizeAndroidAbi(it.abi) == normalizedAbi }) {
        missing += "Android LWJGL bridge"
    }
    if (artifacts.none { it.role == AndroidNativeRole.GLFW && it.packaged && normalizeAndroidAbi(it.abi) == normalizedAbi }) {
        missing += "Android GLFW window/input bridge"
    }
    if (artifacts.none { it.role == AndroidNativeRole.OPENAL && it.packaged && normalizeAndroidAbi(it.abi) == normalizedAbi }) {
        missing += "Android OpenAL audio backend"
    }
    notes += "Mojang desktop native classifiers are not interchangeable with Android NDK libraries."
    notes += "A packaged library is not considered runtime-compatible until it is loaded and smoke-tested on-device."
    return NativeCompatibilityReport(missing.isEmpty() && rejected.isEmpty(), missing.distinct(), rejected, notes)
}
