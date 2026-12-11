package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class AndroidRuntimeInstallResult(
    val installedDirectory: String,
    val javaMajor: Int,
    val bytesDownloaded: Long
)

/**
 * Installs only catalog-described ARM64 Android runtimes. It verifies HTTPS,
 * exact byte count and SHA-256 before extraction, then atomically publishes.
 * The installer does not mark the runtime launch-ready; startup validation
 * remains a separate required step.
 */
suspend fun installAndroidRuntimePackage(
    runtime: AndroidRuntimePackage,
    deviceArchitecture: String,
    requiredJavaMajor: Int?,
    onProgress: (Long, Long) -> Unit = {}
): AndroidRuntimeInstallResult = withContext(Dispatchers.IO) {
    val packageCheck = validateAndroidRuntimePackage(runtime, deviceArchitecture, requiredJavaMajor)
    require(packageCheck.accepted) { packageCheck.reasons.joinToString(" ") }

    val root = VoxelLauncherApplication.context.filesDir.canonicalFile
    val runtimeRoot = File(root, "runtimes").canonicalFile
    check(runtimeRoot.path.startsWith(root.path + File.separator))
    runtimeRoot.mkdirs()
    val staging = File(runtimeRoot, ".staging-${runtime.javaMajor}")
    val archive = File(runtimeRoot, ".runtime-${runtime.javaMajor}.zip.part")
    val target = File(runtimeRoot, runtime.javaMajor.toString())
    val backup = File(runtimeRoot, ".backup-${runtime.javaMajor}")
    staging.deleteRecursively()
    archive.delete()

    val connection = (URL(runtime.archiveUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 90_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "VoxelLauncher/0.1.0")
    }
    try {
        connection.connect()
        check(connection.url.protocol.equals("https", ignoreCase = true)) { "Runtime download redirected away from HTTPS." }
        check(connection.responseCode in 200..299) { "Runtime download failed: HTTP ${connection.responseCode}" }
        var received = 0L
        connection.inputStream.use { input ->
            FileOutputStream(archive).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    received += count
                    check(received <= runtime.archiveSizeBytes) { "Runtime archive exceeds catalog size." }
                    output.write(buffer, 0, count)
                    onProgress(received, runtime.archiveSizeBytes)
                }
                output.fd.sync()
            }
        }
        check(received == runtime.archiveSizeBytes) { "Runtime archive size mismatch." }
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        check(actualHash.equals(runtime.archiveSha256, ignoreCase = true)) { "Runtime SHA-256 verification failed." }

        staging.mkdirs()
        var extractedBytes = 0L
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                val archivePrefix = runtime.archiveRoot.trimEnd('/')
                if (archivePrefix.isNotBlank() && name != archivePrefix && !name.startsWith("$archivePrefix/")) {
                    zip.closeEntry()
                    continue
                }
                val normalized = if (archivePrefix.isBlank()) name
                    else name.removePrefix(archivePrefix + "/")
                if (normalized.isBlank()) {
                    zip.closeEntry()
                    continue
                }
                require(!normalized.startsWith("/") && normalized.split('/').none { it == ".." || it.isBlank() }) {
                    "Unsafe runtime archive entry."
                }
                val output = File(staging, normalized).canonicalFile
                check(output.path.startsWith(staging.canonicalPath + File.separator) || output == staging.canonicalFile) {
                    "Runtime archive path escaped staging directory."
                }
                if (entry.isDirectory) output.mkdirs() else {
                    output.parentFile?.mkdirs()
                    output.outputStream().buffered().use { destination ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            extractedBytes += count
                            check(extractedBytes <= 2_500_000_000L) { "Runtime archive expands beyond the 2.5 GB safety limit." }
                            destination.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        val layout = inspectAndroidRuntimeLayout(staging)
        check(layout.complete) { "Runtime extraction incomplete: ${layout.detail}" }
        val release = layout.releaseFile.readText()
        val version = Regex("""JAVA_VERSION="([^"]+)"""").find(release)?.groupValues?.getOrNull(1)
        val major = version?.removePrefix("1.")?.substringBefore('.')?.toIntOrNull()
            ?: version?.substringBefore('.')?.toIntOrNull()
        check(major == runtime.javaMajor) { "Runtime metadata Java version does not match catalog." }
        layout.javaExecutable.setExecutable(true, true)

        backup.deleteRecursively()
        if (target.exists()) check(target.renameTo(backup)) { "Could not preserve previous runtime." }
        if (!staging.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            error("Could not publish Android runtime.")
        }
        backup.deleteRecursively()
        AndroidRuntimeInstallResult(target.absolutePath, runtime.javaMajor, received)
    } catch (error: Throwable) {
        staging.deleteRecursively()
        throw error
    } finally {
        archive.delete()
        connection.disconnect()
    }
}
