package com.zennbu.voxellauncher

data class AndroidRuntimePackage(
    val javaMajor: Int,
    val architecture: String,
    val archiveUrl: String,
    val archiveSha256: String,
    val archiveSizeBytes: Long,
    val archiveRoot: String = "",
    val archiveFormat: String = "zip"
)

data class AndroidRuntimePackageCheck(
    val accepted: Boolean,
    val reasons: List<String>
)

fun validateAndroidRuntimePackage(
    runtime: AndroidRuntimePackage,
    deviceArchitecture: String,
    requiredJavaMajor: Int?
): AndroidRuntimePackageCheck {
    val reasons = mutableListOf<String>()
    val normalizedArch = deviceArchitecture.lowercase()
    if (normalizedArch !in setOf("aarch64", "arm64-v8a", "arm64")) {
        reasons += "Only ARM64 Android runtimes are currently supported."
    }
    if (runtime.architecture.lowercase() !in setOf("aarch64", "arm64-v8a", "arm64")) {
        reasons += "Runtime archive is not an ARM64 Android build."
    }
    if (requiredJavaMajor != null && runtime.javaMajor != requiredJavaMajor) {
        reasons += "Runtime Java ${runtime.javaMajor} does not match required Java ${requiredJavaMajor}."
    }
    if (runtime.javaMajor < 8) reasons += "Invalid Java major version."
    if (!runtime.archiveUrl.startsWith("https://")) reasons += "Runtime archive must use HTTPS."
    if (!runtime.archiveSha256.matches(Regex("^[a-fA-F0-9]{64}$"))) reasons += "A valid SHA-256 digest is required."
    if (runtime.archiveSizeBytes <= 0L) reasons += "Archive size must be positive."
    if (runtime.archiveFormat !in setOf("zip", "tar.xz")) reasons += "Unsupported runtime archive format."
    if (runtime.archiveRoot.startsWith("/") || runtime.archiveRoot.split('/').any { it == ".." }) {
        reasons += "Unsafe archive root."
    }
    return AndroidRuntimePackageCheck(reasons.isEmpty(), reasons)
}
