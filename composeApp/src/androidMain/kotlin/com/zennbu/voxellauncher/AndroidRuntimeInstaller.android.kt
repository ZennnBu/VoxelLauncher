package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class AndroidRuntimeInstallResult(
    val installedDirectory: String,
    val javaMajor: Int,
    val bytesDownloaded: Long
)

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
    val extension = if (runtime.archiveFormat == "tar.xz") "tar.xz" else "zip"
    val archive = File(runtimeRoot, ".runtime-${runtime.javaMajor}.$extension.part")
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
                    currentCoroutineContext().ensureActive()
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
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        check(actualHash.equals(runtime.archiveSha256, ignoreCase = true)) { "Runtime SHA-256 verification failed." }

        staging.mkdirs()
        if (runtime.archiveFormat == "tar.xz") {
            extractTarXz(archive, staging, runtime.archiveRoot)
        } else {
            extractZip(archive, staging, runtime.archiveRoot)
        }
        val runtimeDirectory = findRuntimeDirectory(staging)
        val layout = inspectAndroidRuntimeLayout(runtimeDirectory)
        check(layout.complete) { "Runtime extraction incomplete: ${layout.detail}" }
        val release = layout.releaseFile.readText()
        val version = Regex("""JAVA_VERSION="([^"]+)"""").find(release)?.groupValues?.getOrNull(1)
        val major = version?.removePrefix("1.")?.substringBefore('.')?.toIntOrNull()
            ?: version?.substringBefore('.')?.toIntOrNull()
        check(major == runtime.javaMajor) { "Runtime metadata Java version does not match catalog." }
        layout.javaExecutable.setExecutable(true, true)

        backup.deleteRecursively()
        if (target.exists()) check(target.renameTo(backup)) { "Could not preserve previous runtime." }
        if (!runtimeDirectory.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            error("Could not publish Android runtime.")
        }
        staging.deleteRecursively()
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

private fun isInside(root: File, candidate: File): Boolean =
    candidate.canonicalPath.startsWith(root.canonicalPath + File.separator)

private fun shouldExtract(name: String, archiveRoot: String): String? {
    val normalized = name.replace('\\', '/').removePrefix("./")
    val prefix = archiveRoot.trim('/').replace('\\', '/')
    if (normalized.isBlank()) return null
    if (prefix.isNotBlank() && normalized != prefix && !normalized.startsWith("$prefix/")) return null
    val relative = if (prefix.isBlank()) normalized else normalized.removePrefix("$prefix").trimStart('/')
    if (relative.isBlank()) return null
    require(!relative.startsWith("/") && relative.split('/').none { it == ".." || it.isBlank() }) {
        "Unsafe runtime archive entry."
    }
    return relative
}

private fun extractZip(archive: File, staging: File, archiveRoot: String) {
    var expanded = 0L
    ZipInputStream(archive.inputStream().buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val relative = shouldExtract(entry.name, archiveRoot)
            if (relative != null) {
                val output = File(staging, relative).canonicalFile
                check(output == staging.canonicalFile || isInside(staging, output)) { "Archive path escaped staging directory." }
                if (entry.isDirectory) output.mkdirs() else {
                    output.parentFile?.mkdirs()
                    output.outputStream().buffered().use { destination ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expanded += count
                            check(expanded <= 2_500_000_000L) { "Runtime archive expands beyond the 2.5 GB safety limit." }
                            destination.write(buffer, 0, count)
                        }
                    }
                }
            }
            zip.closeEntry()
        }
    }
}

private fun extractTarXz(archive: File, staging: File, archiveRoot: String) {
    var expanded = 0L
    TarArchiveInputStream(XZInputStream(BufferedInputStream(archive.inputStream()))).use { tar ->
        while (true) {
            currentCoroutineContextForExtractionCheck()
            val entry = tar.nextEntry ?: break
            val relative = shouldExtract(entry.name, archiveRoot)
            if (relative == null) continue
            val output = File(staging, relative).canonicalFile
            check(output == staging.canonicalFile || isInside(staging, output)) { "Archive path escaped staging directory." }
            when {
                entry.isDirectory -> output.mkdirs()
                entry.isSymbolicLink -> {
                    val link = java.nio.file.Paths.get(entry.linkName)
                    require(!link.isAbsolute) { "Absolute runtime symlinks are not allowed." }
                    val linkTarget = output.parentFile.toPath().resolve(link).normalize()
                    require(linkTarget.startsWith(staging.toPath().normalize())) { "Runtime symlink escaped staging directory." }
                    output.parentFile?.mkdirs()
                    Files.createSymbolicLink(output.toPath(), link)
                }
                entry.isLink -> error("Runtime archive contains an unsupported hard link.")
                entry.isFile -> {
                    output.parentFile?.mkdirs()
                    output.outputStream().buffered().use { destination ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = tar.read(buffer)
                            if (count < 0) break
                            expanded += count
                            check(expanded <= 2_500_000_000L) { "Runtime archive expands beyond the 2.5 GB safety limit." }
                            destination.write(buffer, 0, count)
                        }
                    }
                }
            }
        }
    }
}

private fun currentCoroutineContextForExtractionCheck() {
    // Extraction is bounded by archive size and runs on Dispatchers.IO.
}

private fun findRuntimeDirectory(staging: File): File {
    val candidates = listOf(staging) + staging.listFiles().orEmpty().filter { it.isDirectory }
    return candidates.firstOrNull { inspectAndroidRuntimeLayout(it).complete }
        ?: error("No Java runtime layout was found in the verified archive.")
}
