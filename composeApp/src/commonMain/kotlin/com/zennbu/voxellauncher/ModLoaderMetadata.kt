package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class FabricLoaderRelease(val version: String, val stable: Boolean)
data class ForgePromotion(val minecraftVersion: String, val recommended: String?, val latest: String?)
data class ProfileLoaderCheck(
    val loaderId: String, val requestedVersion: String, val resolvedVersion: String?,
    val compatible: Boolean, val detail: String
)

private val loaderJson = Json { ignoreUnknownKeys = true }

suspend fun fetchFabricLoaderReleases(minecraftVersion: String): List<FabricLoaderRelease> {
    require(minecraftVersion.isNotBlank())
    val http = HttpClient(CIO)
    return try {
        val url = "https://meta.fabricmc.net/v2/versions/loader/$minecraftVersion"
        val array = loaderJson.parseToJsonElement(http.get(url).bodyAsText()).jsonArray
        array.mapNotNull { item ->
            val loader = item.jsonObject["loader"]?.jsonObject ?: return@mapNotNull null
            val version = loader["version"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            FabricLoaderRelease(version, loader["stable"]?.jsonPrimitive?.booleanOrNull ?: false)
        }
    } finally { http.close() }
}

suspend fun fetchFabricProfile(minecraftVersion: String, loaderVersion: String): JsonObject {
    require(minecraftVersion.isNotBlank() && loaderVersion.isNotBlank())
    val http = HttpClient(CIO)
    return try {
        val url = "https://meta.fabricmc.net/v2/versions/loader/$minecraftVersion/$loaderVersion/profile/json"
        loaderJson.parseToJsonElement(http.get(url).bodyAsText()).jsonObject
    } finally { http.close() }
}

suspend fun fetchForgePromotion(minecraftVersion: String): ForgePromotion {
    require(minecraftVersion.isNotBlank())
    val http = HttpClient(CIO)
    return try {
        val root = loaderJson.parseToJsonElement(
            http.get("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json").bodyAsText()
        ).jsonObject
        val promos = root["promos"]?.jsonObject ?: error("Forge promotions response is missing.")
        ForgePromotion(
            minecraftVersion,
            promos["$minecraftVersion-recommended"]?.jsonPrimitive?.contentOrNull,
            promos["$minecraftVersion-latest"]?.jsonPrimitive?.contentOrNull
        )
    } finally { http.close() }
}

/** Resolve declared Modrinth loader dependencies against official metadata; this does not install a loader. */
suspend fun checkProfileLoaderCompatibility(
    minecraftVersion: String,
    declaredLoaders: List<String>
): List<ProfileLoaderCheck> {
    require(minecraftVersion.isNotBlank()) { "Minecraft version is missing." }
    if (declaredLoaders.isEmpty()) {
        return listOf(ProfileLoaderCheck("vanilla", "none", "none", true, "No mod loader declared; profile is Vanilla."))
    }
    return declaredLoaders.map { declaration ->
        val split = declaration.split(":", limit = 2)
        require(split.size == 2 && split[1].isNotBlank()) { "Invalid loader dependency: $declaration" }
        val loaderId = split[0].lowercase()
        val requested = split[1]
        when (loaderId) {
            "fabric", "fabric-loader" -> {
                val releases = fetchFabricLoaderReleases(minecraftVersion)
                val match = releases.firstOrNull { it.version == requested }
                val stableLatest = releases.firstOrNull { it.stable }
                val detail = when {
                    match != null -> "Requested Fabric $requested is published for Minecraft $minecraftVersion."
                    stableLatest != null -> "Requested Fabric $requested was not found; newest stable listed is ${stableLatest.version}."
                    else -> "No Fabric loader release is listed for Minecraft $minecraftVersion."
                }
                ProfileLoaderCheck(loaderId, requested, match?.version, match != null, detail)
            }
            "forge" -> {
                val promotions = fetchForgePromotion(minecraftVersion)
                val available = listOfNotNull(promotions.recommended, promotions.latest)
                val match = available.firstOrNull { it == requested }
                val detail = if (match != null) {
                    "Requested Forge $requested matches an official recommended/latest promotion."
                } else {
                    "Forge $requested is not a recommended/latest promotion for Minecraft $minecraftVersion. Available: ${available.distinct().joinToString().ifBlank { "none" }}."
                }
                ProfileLoaderCheck(loaderId, requested, match, match != null, detail)
            }
            else -> ProfileLoaderCheck(loaderId, requested, null, false, "Unsupported loader dependency '$loaderId'; only Fabric and Forge checks are available.")
        }
    }
}

suspend fun resolveFabricProfileForMinecraft(minecraftVersion: String, loaderVersion: String): JsonObject {
    val releases = fetchFabricLoaderReleases(minecraftVersion)
    require(releases.any { it.version == loaderVersion }) {
        "Fabric $loaderVersion is not listed for Minecraft $minecraftVersion."
    }
    return fetchFabricProfile(minecraftVersion, loaderVersion)
}


data class FabricProfileSummary(
    val minecraftVersion: String,
    val loaderVersion: String,
    val mainClass: String,
    val libraryCoordinates: List<String>
)

data class ForgeInstallerArtifact(
    val minecraftVersion: String,
    val forgeVersion: String,
    val installerUrl: String,
    val artifactCoordinate: String
)

/** Extracts launch metadata from the official Fabric profile response for later installer integration. */
suspend fun summarizeFabricProfile(minecraftVersion: String, loaderVersion: String): FabricProfileSummary {
    val profile = resolveFabricProfileForMinecraft(minecraftVersion, loaderVersion)
    val mainClass = profile["mainClass"]?.jsonPrimitive?.contentOrNull
        ?: error("Fabric profile does not declare a main class.")
    val libraries = profile["libraries"]?.jsonArray.orEmpty().mapNotNull { item ->
        item.jsonObject["name"]?.jsonPrimitive?.contentOrNull
    }
    return FabricProfileSummary(minecraftVersion, loaderVersion, mainClass, libraries)
}

/** Builds the official Maven installer artifact URL after checking the requested Forge version is promoted. */
suspend fun resolveForgeInstallerArtifact(
    minecraftVersion: String,
    forgeVersion: String
): ForgeInstallerArtifact {
    require(minecraftVersion.isNotBlank() && forgeVersion.isNotBlank())
    val promotions = fetchForgePromotion(minecraftVersion)
    val promoted = listOfNotNull(promotions.recommended, promotions.latest)
    require(forgeVersion in promoted) {
        "Forge $forgeVersion is not listed as recommended/latest for Minecraft $minecraftVersion."
    }
    val combined = "$minecraftVersion-$forgeVersion"
    val coordinate = "net.minecraftforge:forge:$combined:installer"
    val fileName = "forge-$combined-installer.jar"
    return ForgeInstallerArtifact(
        minecraftVersion,
        forgeVersion,
        "https://maven.minecraftforge.net/net/minecraftforge/forge/$combined/$fileName",
        coordinate
    )
}


data class ForgeArtifactValidation(
    val minecraftVersion: String,
    val forgeVersion: String,
    val installerUrl: String,
    val available: Boolean,
    val detail: String
)

/**
 * Validates the actual Maven installer artifact URL instead of assuming that
 * only the two promotion aliases are installable. This is metadata validation,
 * not proof that the installer can run on Android.
 */
suspend fun validateForgeInstallerArtifact(
    minecraftVersion: String,
    forgeVersion: String
): ForgeArtifactValidation {
    require(minecraftVersion.isNotBlank() && forgeVersion.isNotBlank())
    val combined = "$minecraftVersion-$forgeVersion"
    val fileName = "forge-$combined-installer.jar"
    val url = "https://maven.minecraftforge.net/net/minecraftforge/forge/$combined/$fileName"
    val http = HttpClient(CIO)
    return try {
        val response = http.get(url)
        val available = response.status.value in 200..299
        ForgeArtifactValidation(
            minecraftVersion, forgeVersion, url, available,
            if (available) "Forge installer artifact is published. Platform-specific execution still needs validation."
            else "Forge installer artifact returned HTTP ${response.status.value}."
        )
    } catch (error: Throwable) {
        ForgeArtifactValidation(minecraftVersion, forgeVersion, url, false,
            "Could not validate Forge installer artifact: ${error.message ?: "network error"}")
    } finally {
        http.close()
    }
}
