package com.zennbu.voxellauncher

import java.io.File
import java.util.Locale

actual suspend fun installManagedJavaRuntime(javaMajorVersion: Int): JavaRuntimeInfo {
    require(javaMajorVersion >= 8)
    val platform = detectLauncherPlatform()
    val os = when (platform.targetOs) {
        MinecraftTargetOs.WINDOWS -> "windows"
        MinecraftTargetOs.OSX -> "mac"
        MinecraftTargetOs.LINUX -> "linux"
    }
    val arch = when (platform.architecture) {
        "x86_64" -> "x64"
        "aarch64" -> "aarch64"
        "x86" -> "x86"
        else -> error("Unsupported desktop Java architecture: ${platform.architecture}")
    }
    val release = fetchTemurinRuntimeRelease(javaMajorVersion, os, arch)
    val root = File(defaultMinecraftDirectory(), "runtimes").apply { mkdirs() }.canonicalFile
    val destination = File(root, "temurin-$javaMajorVersion").canonicalFile
    check(destination.path.startsWith(root.path + File.separator)) { "Unsafe runtime destination." }
    check(!destination.exists()) { "A managed Java $javaMajorVersion runtime already exists." }
    val archive = File(root, "temurin-$javaMajorVersion.download")
    try {
        platformDownloadFile(release.downloadUrl, archive.absolutePath, null, null) { }
        release.sha256?.let { checksum ->
            check(platformVerifyFileHash(archive.absolutePath, "SHA-256", checksum)) {
                "Temurin archive SHA-256 verification failed."
            }
        } ?: error("Temurin API did not provide an archive checksum.")
        check(destination.mkdirs()) { "Could not create runtime destination." }
        when {
            release.archiveType.equals("zip", true) -> platformExtractZip(archive.absolutePath, destination.absolutePath)
            release.archiveType.contains("tar", true) -> {
                val listing = ProcessBuilder("tar", "-tzf", archive.absolutePath).redirectErrorStream(true).start()
                val entries = listing.inputStream.bufferedReader().readLines()
                check(listing.waitFor() == 0) { "Could not inspect Temurin archive." }
                require(entries.all { name ->
                    val normalized = name.replace('\\', '/')
                    !normalized.startsWith("/") && !normalized.split('/').any { it == ".." }
                }) { "Temurin archive contains an unsafe path." }
                val extract = ProcessBuilder("tar", "-xzf", archive.absolutePath, "-C", destination.absolutePath)
                    .redirectErrorStream(true).start()
                val output = extract.inputStream.bufferedReader().readText()
                check(extract.waitFor() == 0) { "Temurin extraction failed: $output" }
            }
            else -> error("Unsupported Temurin archive format: ${release.archiveType}")
        }
        val executableName = if (os == "windows") "java.exe" else "java"
        val java = destination.walkTopDown().firstOrNull { it.isFile && it.name == executableName }
            ?: error("Java executable was not found in the extracted runtime.")
        if (os != "windows") java.setExecutable(true, true)
        File(defaultMinecraftDirectory(), "managed-java-path.txt").writeText(java.absolutePath)
        return JavaRuntimeInfo(true, release.version, javaMajorVersion, java.absolutePath,
            "Managed Temurin Java $javaMajorVersion installed")
    } catch (error: Throwable) {
        destination.deleteRecursively()
        throw error
    } finally {
        archive.delete()
    }
}
