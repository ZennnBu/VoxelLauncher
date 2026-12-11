package com.zennbu.voxellauncher

enum class AndroidGraphicsPackageKind {
    GL4ES,
    LTW,
    ZINK,
    TURNIP,
    FREEDRENO
}

data class AndroidGraphicsLibrary(
    val fileName: String,
    val abi: String,
    val sha256: String,
    val licenseId: String,
    val sourceUrl: String,
    val sizeBytes: Long = 0L
)

data class AndroidGraphicsPackageManifest(
    val kind: AndroidGraphicsPackageKind,
    val version: String,
    val minimumApi: Int,
    val supportedAbis: Set<String>,
    val libraries: List<AndroidGraphicsLibrary>,
    val upstreamProject: String
)

data class GraphicsPackageCheck(
    val accepted: Boolean,
    val reasons: List<String>
)

fun validateGraphicsPackageManifest(
    manifest: AndroidGraphicsPackageManifest,
    deviceAbi: String,
    apiLevel: Int
): GraphicsPackageCheck {
    val reasons = mutableListOf<String>()
    if (manifest.version.isBlank()) reasons += "Package version is missing."
    if (manifest.minimumApi < 26 || apiLevel < manifest.minimumApi) reasons += "Android API level is not supported."
    if (deviceAbi !in manifest.supportedAbis) reasons += "Graphics package does not support this device ABI."
    if (manifest.upstreamProject.isBlank()) reasons += "Upstream attribution is required."
    if (manifest.libraries.isEmpty()) reasons += "No native libraries are declared."
    manifest.libraries.forEach { library ->
        if (library.fileName.contains('/') || library.fileName.contains('\\')) reasons += "Invalid native library filename."
        if (library.abi != deviceAbi) reasons += "${library.fileName}: ABI mismatch."
        if (!library.sha256.matches(Regex("^[a-fA-F0-9]{64}$"))) reasons += "${library.fileName}: invalid SHA-256."
        if (!library.sourceUrl.startsWith("https://")) reasons += "${library.fileName}: HTTPS source required."
        if (library.licenseId.isBlank()) reasons += "${library.fileName}: license metadata missing."
        if (library.sizeBytes <= 0L) reasons += "${library.fileName}: exact package size is required."
    }
    return GraphicsPackageCheck(reasons.isEmpty(), reasons)
}
