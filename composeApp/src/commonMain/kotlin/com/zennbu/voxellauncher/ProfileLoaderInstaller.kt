package com.zennbu.voxellauncher

import kotlinx.serialization.json.*

data class LoaderInstallResult(val loader: String, val version: String, val installedLibraries: Int, val status: String, val detail: String)

private val loaderInstallerJson = Json { ignoreUnknownKeys = true; prettyPrint = true }
private val profileIdSafe = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")

private suspend fun readProfileMetadata(directory: String): JsonObject {
    require(platformDirectoryExists(directory)) { "Profile directory does not exist." }
    return loaderInstallerJson.parseToJsonElement(platformReadTextFile("$directory/.voxel-profile.json")).jsonObject
}

private suspend fun writeLoaderStatus(directory: String, metadata: JsonObject, status: String, detail: String) {
    val updated = metadata.toMutableMap()
    updated["loaderInstallStatus"] = JsonPrimitive(status)
    updated["loaderInstallDetail"] = JsonPrimitive(detail.take(500))
    platformWriteTextFile("$directory/.voxel-profile.json",
        loaderInstallerJson.encodeToString(JsonObject.serializer(), JsonObject(updated)))
}

private data class MavenArtifact(val coordinate: String, val relativePath: String, val url: String)

private fun fabricMavenArtifact(library: JsonObject): MavenArtifact {
    val coordinate = library["name"]?.jsonPrimitive?.contentOrNull ?: error("Fabric library coordinate missing.")
    val split = coordinate.split("@", limit = 2)
    val parts = split[0].split(":")
    require(parts.size in 3..4) { "Unsupported Maven coordinate: $coordinate" }
    val extension = split.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "jar"
    val groupPath = parts[0].replace('.', '/')
    val artifact = parts[1]
    val version = parts[2]
    val classifier = parts.getOrNull(3)?.let { "-$it" }.orEmpty()
    val relative = "$groupPath/$artifact/$version/$artifact-$version$classifier.$extension"
    val base = library["url"]?.jsonPrimitive?.contentOrNull?.trimEnd('/') ?: "https://libraries.minecraft.net"
    require(base.startsWith("https://", true)) { "Refusing insecure Maven repository URL." }
    return MavenArtifact(coordinate, relative, "$base/$relative")
}

/** Downloads Fabric's official profile metadata and declared libraries into an imported profile. */
suspend fun installFabricIntoProfile(profileId: String, profilesRoot: String, onProgress: (String) -> Unit = {}): LoaderInstallResult {
    require(profileIdSafe.matches(profileId)) { "Invalid profile ID." }
    val directory = "$profilesRoot/$profileId"
    val metadata = readProfileMetadata(directory)
    val gameVersion = metadata["gameVersion"]?.jsonPrimitive?.contentOrNull ?: error("Minecraft version missing.")
    val declarations = metadata["loaders"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    val requested = declarations.firstOrNull {
        it.startsWith("fabric:", true) || it.startsWith("fabric-loader:", true)
    }?.substringAfter(':') ?: error("This profile does not declare Fabric.")
    val staging = "$directory/.fabric-install-staging"
    check(!platformDirectoryExists(staging)) { "Previous Fabric staging folder exists; remove it before retrying." }
    platformCreateDirectory(staging)
    var downloaded = 0
    try {
        onProgress("Resolving official Fabric profile…")
        val profile = resolveFabricProfileForMinecraft(gameVersion, requested)
        val mainClass = profile["mainClass"]?.jsonPrimitive?.contentOrNull ?: error("Fabric main class missing.")
        val libraries = profile["libraries"]?.jsonArray.orEmpty().map { it.jsonObject }
        for ((index, library) in libraries.withIndex()) {
            val artifact = fabricMavenArtifact(library)
            val destination = "$staging/libraries/${artifact.relativePath}"
            onProgress("Fabric library ${index + 1}/${libraries.size}: ${artifact.coordinate}")
            platformDownloadFile(artifact.url, destination, null, null) { }
            downloaded++
        }
        platformWriteTextFile("$staging/fabric-profile.json",
            loaderInstallerJson.encodeToString(JsonObject.serializer(), profile))
        platformCopyDirectory("$staging/libraries", "$directory/libraries")
        platformCopyDirectory(staging, "$directory/loader/fabric")
        writeLoaderStatus(directory, metadata, "fabric-installed",
            "Fabric $requested metadata and $downloaded libraries installed. Main class: $mainClass")
        platformDeleteDirectory(staging)
        onProgress("Fabric profile installed.")
        return LoaderInstallResult("Fabric", requested, downloaded, "installed",
            "Metadata and libraries installed; the launch profile merge remains pending.")
    } catch (error: Throwable) {
        runCatching { platformDeleteDirectory(staging) }
        runCatching { writeLoaderStatus(directory, metadata, "failed", error.message ?: "Fabric installation failed.") }
        throw error
    }
}

/** Downloads the promoted official Forge installer. It never executes installer code. */
suspend fun downloadForgeInstallerForProfile(profileId: String, profilesRoot: String, onProgress: (String) -> Unit = {}): LoaderInstallResult {
    require(profileIdSafe.matches(profileId)) { "Invalid profile ID." }
    val directory = "$profilesRoot/$profileId"
    val metadata = readProfileMetadata(directory)
    val gameVersion = metadata["gameVersion"]?.jsonPrimitive?.contentOrNull ?: error("Minecraft version missing.")
    val declarations = metadata["loaders"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    val requested = declarations.firstOrNull { it.startsWith("forge:", true) }?.substringAfter(':')
        ?: error("This profile does not declare Forge.")
    val artifact = resolveForgeInstallerArtifact(gameVersion, requested)
    val installerDirectory = "$directory/loader/forge"
    platformCreateDirectory(installerDirectory)
    val destination = "$installerDirectory/forge-$gameVersion-$requested-installer.jar"
    try {
        onProgress("Downloading official Forge installer…")
        platformDownloadFile(artifact.installerUrl, destination, null, null) { bytes ->
            onProgress("Forge installer download: $bytes bytes")
        }
        writeLoaderStatus(directory, metadata, "forge-installer-downloaded",
            "Forge $requested installer downloaded; installer execution and profile merge remain pending.")
        return LoaderInstallResult("Forge", requested, 0, "installer-downloaded", "Saved safely; not executed.")
    } catch (error: Throwable) {
        runCatching { platformDeleteFile(destination) }
        runCatching { writeLoaderStatus(directory, metadata, "failed", error.message ?: "Forge download failed.") }
        throw error
    }
}

/** Re-checks loader compatibility and persists the result in the profile manifest. */
suspend fun reverifyProfileLoaderInstall(profileId: String, profilesRoot: String): List<ProfileLoaderCheck> {
    require(profileIdSafe.matches(profileId)) { "Invalid profile ID." }
    val directory = "$profilesRoot/$profileId"
    val metadata = readProfileMetadata(directory)
    val gameVersion = metadata["gameVersion"]?.jsonPrimitive?.contentOrNull ?: error("Minecraft version missing.")
    val loaders = metadata["loaders"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    val checks = checkProfileLoaderCompatibility(gameVersion, loaders)
    val updated = metadata.toMutableMap()
    updated["loaderCompatibilityStatus"] = JsonPrimitive(if (checks.all { it.compatible }) "compatible" else "incompatible")
    updated["loaderCompatibilityDetail"] = JsonPrimitive(checks.joinToString(" • ") { it.detail }.take(1000))
    platformWriteTextFile("$directory/.voxel-profile.json",
        loaderInstallerJson.encodeToString(JsonObject.serializer(), JsonObject(updated)))
    return checks
}


/** Executes the previously downloaded official Forge installer on desktop and records its result. */
suspend fun executeForgeInstallerForProfile(
    profileId: String,
    profilesRoot: String,
    javaExecutable: String
): LoaderInstallResult {
    require(profileIdSafe.matches(profileId)) { "Invalid profile ID." }
    require(javaExecutable.isNotBlank()) { "Select a Java runtime first." }
    val directory = "$profilesRoot/$profileId"
    val metadata = readProfileMetadata(directory)
    val gameVersion = metadata["gameVersion"]?.jsonPrimitive?.contentOrNull
        ?: error("Profile Minecraft version is missing.")
    val declaredForge = metadata["loaders"]?.jsonArray?.mapNotNull {
        it.jsonPrimitive.contentOrNull
    }?.firstOrNull { it.startsWith("forge:", true) }?.substringAfter(':')
        ?: error("This profile does not declare Forge.")
    val installerDirectory = "$directory/loader/forge"
    val installer = "$installerDirectory/forge-$gameVersion-$declaredForge-installer.jar"
    val log = "$installerDirectory/installer.log"
    try {
        val detail = platformExecuteForgeInstaller(javaExecutable, installer, directory, log)
        val generatedProfile = platformListDirectories("$directory/versions").any { versionFolder ->
            runCatching {
                platformReadTextFile("$directory/versions/$versionFolder/$versionFolder.json")
            }.isSuccess
        }
        check(generatedProfile) { "Forge installer exited successfully but no version profile was generated." }
        writeLoaderStatus(directory, metadata, "forge-installed", detail)
        return LoaderInstallResult("Forge", declaredForge, 0, "installed", detail)
    } catch (error: Throwable) {
        runCatching { writeLoaderStatus(directory, metadata, "failed", error.message ?: "Forge installer failed.") }
        throw error
    }
}
