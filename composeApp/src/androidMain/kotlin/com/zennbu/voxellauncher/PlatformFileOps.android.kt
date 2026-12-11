package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

internal fun launcherFilesRoot(): File =
    VoxelLauncherApplication.context.filesDir

actual suspend fun platformDownloadFile(
    url: String,
    destinationPath: String,
    expectedSha1: String?,
    expectedSize: Long?,
    onBytes: (Long) -> Unit
) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val destination = File(root, destinationPath.removePrefix("/")).canonicalFile
    check(destination.path.startsWith(root.path + File.separator)) { "Unsafe destination path" }
    destination.parentFile?.mkdirs()
    val temporary = File(destination.parentFile, destination.name + ".part")
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 60_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "VoxelLauncher/0.1.0")
    }
    try {
        connection.connect()
        check(connection.responseCode in 200..299) {
            "Download failed (HTTP ${connection.responseCode}): $url"
        }
        var downloaded = 0L
        connection.inputStream.use { input ->
            FileOutputStream(temporary).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    downloaded += count
                    onBytes(downloaded)
                }
                output.fd.sync()
            }
        }
        if (expectedSize != null) check(downloaded == expectedSize) {
            "Size mismatch for ${destination.name}: expected $expectedSize, got $downloaded"
        }
        if (!expectedSha1.isNullOrBlank()) {
            val digest = MessageDigest.getInstance("SHA-1")
            val actual = temporary.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            check(actual.equals(expectedSha1, ignoreCase = true)) {
                "SHA-1 verification failed for ${destination.name}"
            }
        }
        if (destination.exists()) destination.delete()
        check(temporary.renameTo(destination)) { "Could not finalize ${destination.name}" }
    } catch (error: Throwable) {
        temporary.delete()
        throw error
    } finally {
        connection.disconnect()
    }
}

actual suspend fun platformExtractZip(
    archivePath: String,
    destinationDirectory: String
) = withContext(Dispatchers.IO) {
    val root = File(launcherFilesRoot(), destinationDirectory).canonicalFile
    val appRoot = launcherFilesRoot().canonicalFile
    check(root.path.startsWith(appRoot.path + File.separator)) { "Unsafe native directory" }
    root.mkdirs()
    ZipInputStream(launcherFilesRoot().resolve(archivePath).inputStream().buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name.replace('\\', '/')
            if (name.startsWith("META-INF/") || name == "META-INF") {
                zip.closeEntry()
                continue
            }
            val output = File(root, name).canonicalFile
            check(output.path.startsWith(root.path + File.separator) || output == root) {
                "Unsafe native archive entry: $name"
            }
            if (entry.isDirectory) output.mkdirs() else {
                output.parentFile?.mkdirs()
                output.outputStream().buffered().use { zip.copyTo(it) }
            }
            zip.closeEntry()
        }
    }
}

actual suspend fun platformReadTextFile(path: String): String = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val file = File(root, path).canonicalFile
    check(file.path.startsWith(root.path + File.separator)) { "Unsafe read path" }
    file.readText()
}

actual suspend fun platformCopyDirectory(sourcePath: String, destinationPath: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val source = File(root, sourcePath).canonicalFile
    val destination = File(root, destinationPath).canonicalFile
    check(source.path.startsWith(root.path + File.separator) && destination.path.startsWith(root.path + File.separator)) {
        "Unsafe directory copy path"
    }
    if (!source.exists()) return@withContext
    source.walkTopDown().forEach { entry ->
        val relative = entry.relativeTo(source).path
        val target = File(destination, relative).canonicalFile
        check(target.path.startsWith(destination.path + File.separator) || target == destination) { "Unsafe override path" }
        if (entry.isDirectory) target.mkdirs() else {
            target.parentFile?.mkdirs()
            entry.copyTo(target, overwrite = true)
        }
    }
}

actual suspend fun platformVerifyFileHash(path: String, algorithm: String, expectedHash: String): Boolean = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val file = File(root, path).canonicalFile
    check(file.path.startsWith(root.path + File.separator)) { "Unsafe hash path" }
    val digest = MessageDigest.getInstance(algorithm)
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    digest.digest().joinToString("") { "%02x".format(it) }.equals(expectedHash, ignoreCase = true)
}

actual suspend fun platformCreateDirectory(path: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val directory = File(root, path).canonicalFile
    check(directory.path.startsWith(root.path + File.separator)) { "Unsafe profile directory" }
    check(directory.mkdirs() || directory.isDirectory) { "Could not create profile directory" }
}


actual suspend fun platformListFiles(directoryPath: String): List<String> = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val directory = File(root, directoryPath).canonicalFile
    check(directory.path.startsWith(root.path + File.separator)) { "Unsafe content directory" }
    if (!directory.exists()) return@withContext emptyList()
    check(directory.isDirectory) { "Content path is not a directory" }
    directory.listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList()
}

actual suspend fun platformRenameFile(sourcePath: String, destinationPath: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val source = File(root, sourcePath).canonicalFile
    val destination = File(root, destinationPath).canonicalFile
    check(source.path.startsWith(root.path + File.separator) && destination.path.startsWith(root.path + File.separator)) {
        "Unsafe content rename path"
    }
    check(source.isFile && !destination.exists()) { "Source missing or destination already exists" }
    destination.parentFile?.mkdirs()
    check(source.renameTo(destination)) { "Could not rename content file" }
}

actual suspend fun platformDeleteFile(path: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val target = File(root, path).canonicalFile
    check(target.path.startsWith(root.path + File.separator)) { "Unsafe content delete path" }
    check(target.isFile && target.delete()) { "Could not remove content file" }
}


actual suspend fun platformReadLauncherPreferences(): String? = withContext(Dispatchers.IO) {
    val file = File(launcherFilesRoot(), "launcher-preferences.properties")
    file.takeIf { it.isFile }?.readText()
}

actual suspend fun platformWriteLauncherPreferences(contents: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val file = File(root, "launcher-preferences.properties").canonicalFile
    check(file.parentFile == root) { "Unsafe preferences path" }
    val temporary = File(root, "launcher-preferences.properties.tmp")
    temporary.writeText(contents)
    check(!file.exists() || file.delete()) { "Could not replace preferences" }
    check(temporary.renameTo(file)) { "Could not save preferences" }
}


actual suspend fun platformDirectoryExists(path: String): Boolean = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val target = File(root, path).canonicalFile
    check(target.path.startsWith(root.path + File.separator)) { "Unsafe directory path" }
    target.isDirectory
}

actual suspend fun platformRenameDirectory(sourcePath: String, destinationPath: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val source = File(root, sourcePath).canonicalFile
    val destination = File(root, destinationPath).canonicalFile
    check(source.path.startsWith(root.path + File.separator) && destination.path.startsWith(root.path + File.separator)) { "Unsafe directory rename path" }
    check(source.isDirectory && !destination.exists()) { "Source directory missing or destination exists" }
    destination.parentFile?.mkdirs()
    check(source.renameTo(destination)) { "Could not publish imported profile" }
}

actual suspend fun platformDeleteDirectory(path: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val target = File(root, path).canonicalFile
    check(target.path.startsWith(root.path + File.separator)) { "Unsafe directory delete path" }
    if (target.exists()) check(target.deleteRecursively()) { "Could not clean staging directory" }
}


actual suspend fun platformListDirectories(directoryPath: String): List<String> = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val directory = File(root, directoryPath).canonicalFile
    check(directory.path.startsWith(root.path + File.separator)) { "Unsafe profile listing path" }
    if (!directory.exists()) return@withContext emptyList()
    check(directory.isDirectory) { "Profile path is not a directory" }
    directory.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".staging-") }?.map { it.name }?.sorted() ?: emptyList()
}

actual suspend fun platformWriteTextFile(path: String, contents: String) = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val file = File(root, path).canonicalFile
    check(file.path.startsWith(root.path + File.separator)) { "Unsafe text write path" }
    file.parentFile?.mkdirs()
    val temporary = File(file.parentFile, file.name + ".tmp")
    temporary.writeText(contents)
    check(!file.exists() || file.delete()) { "Could not replace profile metadata" }
    check(temporary.renameTo(file)) { "Could not save profile metadata" }
}
