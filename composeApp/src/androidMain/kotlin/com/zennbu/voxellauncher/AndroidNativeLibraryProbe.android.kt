package com.zennbu.voxellauncher

import java.io.File
import java.security.MessageDigest

data class AndroidNativeLoadResult(
    val compatibility: NativeCompatibilityReport,
    val loadedLibraries: List<String>,
    val loadFailures: List<String>
)

/**
 * Verifies hashes and attempts to load only app-private ARM64 native libraries.
 * This is a package/load probe, not proof that GLFW can create a window or
 * OpenAL can produce audio; those require device-level integration tests.
 */
fun probeAndLoadAndroidNativeLibraries(
    artifacts: List<AndroidNativeArtifact>,
    deviceAbi: String,
    nativeDirectory: File
): AndroidNativeLoadResult {
    val root = VoxelLauncherApplication.context.filesDir.canonicalFile
    val directory = nativeDirectory.canonicalFile
    require(directory.path.startsWith(root.path + File.separator)) {
        "Native libraries must be inside launcher-private storage."
    }
    val report = assessAndroidNativeArtifacts(artifacts, deviceAbi)
    if (!report.compatible) return AndroidNativeLoadResult(report, emptyList(), emptyList())

    val loaded = mutableListOf<String>()
    val failures = mutableListOf<String>()
    artifacts.filter { normalizeAndroidAbi(it.abi) == normalizeAndroidAbi(deviceAbi) && it.packaged }.forEach { artifact ->
        artifact.libraryNames.forEach { name ->
            if (!name.matches(Regex("lib[A-Za-z0-9_.+-]+\\.so"))) {
                failures += "${artifact.component}: invalid library filename."
                return@forEach
            }
            val file = File(directory, name).canonicalFile
            if (!file.path.startsWith(directory.path + File.separator) || !file.isFile) {
                failures += "$name: native library file is missing."
                return@forEach
            }
            val expectedHash = artifact.sha256
            if (expectedHash.isNullOrBlank() || !expectedHash.matches(Regex("^[a-fA-F0-9]{64}$"))) {
                failures += "$name: package manifest has no valid SHA-256."
                return@forEach
            }
            val actualHash = file.inputStream().use { input ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                failures += "$name: SHA-256 mismatch."
                return@forEach
            }
            try {
                System.load(file.absolutePath)
                loaded += name
            } catch (error: UnsatisfiedLinkError) {
                failures += "$name: ${error.message ?: "native load failed"}"
            } catch (error: SecurityException) {
                failures += "$name: native load blocked by platform security."
            }
        }
    }
    val finalReport = if (failures.isEmpty()) report else report.copy(
        compatible = false,
        rejectedComponents = report.rejectedComponents + failures
    )
    return AndroidNativeLoadResult(finalReport, loaded, failures)
}
