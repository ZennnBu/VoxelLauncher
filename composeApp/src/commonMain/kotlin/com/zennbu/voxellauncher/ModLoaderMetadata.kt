package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class FabricLoaderRelease(
    val version: String,
    val stable: Boolean
)

data class ForgePromotion(
    val minecraftVersion: String,
    val recommended: String?,
    val latest: String?
)

private val loaderJson = Json { ignoreUnknownKeys = true }

/** Reads loader releases from Fabric's official metadata service. */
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
    } finally {
        http.close()
    }
}

/** Resolves the Fabric profile metadata; installation still needs profile/library integration. */
suspend fun fetchFabricProfile(minecraftVersion: String, loaderVersion: String): JsonObject {
    require(minecraftVersion.isNotBlank() && loaderVersion.isNotBlank())
    val http = HttpClient(CIO)
    return try {
        val url = "https://meta.fabricmc.net/v2/versions/loader/$minecraftVersion/$loaderVersion/profile/json"
        loaderJson.parseToJsonElement(http.get(url).bodyAsText()).jsonObject
    } finally {
        http.close()
    }
}

/** Reads official Forge recommended/latest promotions for a Minecraft version. */
suspend fun fetchForgePromotion(minecraftVersion: String): ForgePromotion {
    require(minecraftVersion.isNotBlank())
    val http = HttpClient(CIO)
    return try {
        val root = loaderJson.parseToJsonElement(
            http.get("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json").bodyAsText()
        ).jsonObject
        val promos = root["promos"]?.jsonObject ?: error("Forge promotions response is missing.")
        ForgePromotion(
            minecraftVersion = minecraftVersion,
            recommended = promos["$minecraftVersion-recommended"]?.jsonPrimitive?.contentOrNull,
            latest = promos["$minecraftVersion-latest"]?.jsonPrimitive?.contentOrNull
        )
    } finally {
        http.close()
    }
}
