package com.zennbu.voxellauncher

import kotlinx.serialization.json.*

data class ImportedModpackProfile(val name: String, val gameVersion: String, val loaders: List<String>, val directory: String, val installedFiles: Int)
private val mrpackJson = Json { ignoreUnknownKeys = true }

private fun safePackRelativePath(path: String): String {
    val normalized = path.replace('\\', '/')
    require(normalized.isNotBlank() && !normalized.startsWith("/") && !normalized.contains(":") &&
        normalized.split('/').none { it == ".." || it.isBlank() }) { "Unsafe path in Modrinth modpack: $path" }
    return normalized
}

/** Stages imports, validates supplied hashes and publishes only complete profiles. */
suspend fun importModrinthModpack(
    archivePath: String, profileId: String, profilesRoot: String, onProgress: (String) -> Unit = {}
): ImportedModpackProfile {
    require(profileId.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid profile name." }
    val workRoot = "$profilesRoot/.staging-$profileId"
    val extractedRoot = "$workRoot/archive"
    val stagedProfile = "$workRoot/profile"
    val profile = "$profilesRoot/$profileId"
    platformCreateDirectory(profilesRoot)
    check(!platformDirectoryExists(profile)) { "A profile named '$profileId' already exists." }
    check(!platformDirectoryExists(workRoot)) { "A previous import with this profile name is still present." }

    try {
        platformCreateDirectory(extractedRoot)
        platformCreateDirectory(stagedProfile)
        platformExtractZip(archivePath, extractedRoot)
        val manifest = mrpackJson.parseToJsonElement(platformReadTextFile("$extractedRoot/modrinth.index.json")).jsonObject
        require(manifest["formatVersion"]?.jsonPrimitive?.intOrNull == 1) { "Unsupported Modrinth modpack format." }
        val name = manifest["name"]?.jsonPrimitive?.contentOrNull ?: profileId
        val dependencies = manifest["dependencies"]?.jsonObject ?: error("Modpack dependencies are missing.")
        val gameVersion = dependencies["minecraft"]?.jsonPrimitive?.contentOrNull ?: error("Minecraft version is missing.")
        val loaders = dependencies.filterKeys { it != "minecraft" }.mapNotNull { (key, value) ->
            value.jsonPrimitive.contentOrNull?.let { "$key:$it" }
        }
        val files = manifest["files"]?.jsonArray.orEmpty()
        var installed = 0
        for ((index, item) in files.withIndex()) {
            val obj = item.jsonObject
            val path = safePackRelativePath(obj["path"]?.jsonPrimitive?.contentOrNull ?: error("File path missing."))
            if (obj["env"]?.jsonObject?.get("client")?.jsonPrimitive?.contentOrNull == "unsupported") continue
            val hashes = obj["hashes"]?.jsonObject ?: error("Hashes are missing for $path.")
            val sha512 = hashes["sha512"]?.jsonPrimitive?.contentOrNull
            val sha1 = hashes["sha1"]?.jsonPrimitive?.contentOrNull
            require(!sha512.isNullOrBlank() || !sha1.isNullOrBlank()) { "No supported integrity hash was provided for $path." }
            val url = obj["downloads"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull ?: error("No download URL for $path")
            require(url.startsWith("https://", ignoreCase = true)) { "Refusing non-HTTPS modpack download URL for $path." }
            val size = obj["fileSize"]?.jsonPrimitive?.longOrNull ?: error("File size is missing for $path.")
            onProgress("Downloading ${index + 1}/${files.size}: $path")
            val destination = "$stagedProfile/$path"
            platformDownloadFile(url, destination, null, size) { }
            if (!sha512.isNullOrBlank()) check(platformVerifyFileHash(destination, "SHA-512", sha512)) { "SHA-512 verification failed for $path" }
            if (!sha1.isNullOrBlank()) check(platformVerifyFileHash(destination, "SHA-1", sha1)) { "SHA-1 verification failed for $path" }
            installed++
        }
        val overrides = safePackRelativePath(manifest["overrides"]?.jsonPrimitive?.contentOrNull ?: "overrides")
        onProgress("Applying overrides…")
        platformCopyDirectory("$extractedRoot/$overrides", stagedProfile)
        val clientOverrides = safePackRelativePath(manifest["clientOverrides"]?.jsonPrimitive?.contentOrNull ?: "client-overrides")
        onProgress("Applying client overrides…")
        platformCopyDirectory("$extractedRoot/$clientOverrides", stagedProfile)
        // Each imported instance owns separate game data directories.
        listOf("mods", "resourcepacks", "saves", "config", "screenshots").forEach { folder ->
            platformCreateDirectory("$stagedProfile/$folder")
        }
        val profileMetadata = buildJsonObject {
            put("profileId", JsonPrimitive(profileId))
            put("name", JsonPrimitive(name))
            put("gameVersion", JsonPrimitive(gameVersion))
            put("loaders", JsonArray(loaders.map { JsonPrimitive(it) }))
            put("installedFiles", JsonPrimitive(installed))
            put("baseGameInstalled", JsonPrimitive(false))
            put("baseGameVersion", JsonPrimitive(gameVersion))
            put("baseGameDirectory", JsonPrimitive(defaultMinecraftDirectory()))
            put("format", JsonPrimitive("modrinth"))
            put("gameDirectory", JsonPrimitive(profile))
            put("modsDirectory", JsonPrimitive("$profile/mods"))
            put("resourcePacksDirectory", JsonPrimitive("$profile/resourcepacks"))
            put("savesDirectory", JsonPrimitive("$profile/saves"))
            put("configDirectory", JsonPrimitive("$profile/config"))
            put("loaderInstallStatus", JsonPrimitive("pending"))
        }
        platformWriteTextFile("$stagedProfile/.voxel-profile.json", profileMetadata.toString())
        check(!platformDirectoryExists(profile)) { "Profile destination appeared during import." }
        platformRenameDirectory(stagedProfile, profile)
        platformDeleteDirectory(workRoot)
        onProgress("Modpack import complete.")
        return ImportedModpackProfile(name, gameVersion, loaders, profile, installed)
    } catch (error: Throwable) {
        runCatching { platformDeleteDirectory(workRoot) }
        throw error
    }
}
