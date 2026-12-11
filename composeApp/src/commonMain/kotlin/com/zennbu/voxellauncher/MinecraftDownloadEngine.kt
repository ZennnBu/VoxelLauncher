package com.zennbu.voxellauncher

data class DownloadProgress(
    val completedBytes: Long,
    val totalBytes: Long,
    val currentFile: String
) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else
            (completedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
}

expect suspend fun platformDownloadFile(
    url: String,
    destinationPath: String,
    expectedSha1: String?,
    expectedSize: Long?,
    onBytes: (Long) -> Unit
)

expect suspend fun platformExtractZip(
    archivePath: String,
    destinationDirectory: String
)

suspend fun downloadMinecraftInstallPlan(
    plan: MinecraftInstallPlan,
    gameDirectory: String,
    onProgress: (DownloadProgress) -> Unit = {}
): String {
    val librariesDirectory = "$gameDirectory/libraries"
    val assetsDirectory = "$gameDirectory/assets"
    val versionsDirectory = "$gameDirectory/versions/${plan.versionId}"
    val nativesDirectory = "$gameDirectory/versions/${plan.versionId}/natives"

    val artifacts = buildList {
        plan.client?.let {
            add(it.copy(relativePath = "versions/${plan.versionId}/${plan.versionId}.jar"))
        }
        addAll(plan.libraries.mapNotNull { item -> item.relativePath?.let { item.copy(relativePath = "libraries/$it") } })
        addAll(plan.nativeLibraries.mapNotNull { item -> item.relativePath?.let { item.copy(relativePath = "libraries/$it") } })
        plan.assetIndex?.let { add(it) }
        addAll(plan.assetObjects)
    }.distinctBy { it.relativePath ?: it.url }

    val total = artifacts.sumOf { it.size ?: 0L }
    var completed = 0L
    val nativeArchives = mutableListOf<String>()

    for (artifact in artifacts) {
        val relative = artifact.relativePath
            ?: error("Missing install path for ${artifact.name}")
        require(!relative.startsWith("/") && !relative.contains("\\") &&
            relative.split('/').none { it == ".." || it.isBlank() }) {
            "Unsafe download path: $relative"
        }
        val destination = "$gameDirectory/$relative"
        platformDownloadFile(
            url = artifact.url,
            destinationPath = destination,
            expectedSha1 = artifact.sha1,
            expectedSize = artifact.size
        ) { fileBytes ->
            onProgress(DownloadProgress(completed + fileBytes, total, artifact.name))
        }
        completed += artifact.size ?: 0L
        if (artifact.isNative) nativeArchives += destination
        onProgress(DownloadProgress(completed, total, artifact.name))
    }

    nativeArchives.forEach { archive ->
        platformExtractZip(archive, nativesDirectory)
    }
    return versionsDirectory
}

expect suspend fun platformReadTextFile(path: String): String
expect suspend fun platformCopyDirectory(sourcePath: String, destinationPath: String)
expect suspend fun platformVerifyFileHash(path: String, algorithm: String, expectedHash: String): Boolean

expect suspend fun platformCreateDirectory(path: String)


/** Lists direct files in a launcher-managed game subfolder. */
expect suspend fun platformListFiles(directoryPath: String): List<String>
expect suspend fun platformRenameFile(sourcePath: String, destinationPath: String)
expect suspend fun platformDeleteFile(path: String)


/** Directory operations used for atomic profile publication and failed-import cleanup. */
expect suspend fun platformDirectoryExists(path: String): Boolean
expect suspend fun platformRenameDirectory(sourcePath: String, destinationPath: String)
expect suspend fun platformDeleteDirectory(path: String)

/** Profile-manager filesystem operations. */
expect suspend fun platformListDirectories(directoryPath: String): List<String>
expect suspend fun platformWriteTextFile(path: String, contents: String)
