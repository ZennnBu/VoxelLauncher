package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class MinecraftVersion(
    val id: String,
    val type: String,
    val metadataUrl: String
)

data class MinecraftVersionDetails(
    val id: String,
    val mainClass: String,
    val javaMajorVersion: Int?,
    val clientDownloadUrl: String?,
    val clientDownloadSize: Long?,
    val assetIndexId: String?,
    val libraryCount: Int
)

private const val VERSION_MANIFEST_URL =
    "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

private val minecraftJson = Json { ignoreUnknownKeys = true }

private fun versionMetadataClient() = HttpClient(CIO) {
    expectSuccess = true
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        requestTimeoutMillis = 45_000
        socketTimeoutMillis = 30_000
    }
}

private suspend fun readBoundedMetadata(client: HttpClient, url: String, label: String): String {
    require(url.startsWith("https://", ignoreCase = true)) { "Metadata URL must use HTTPS." }
    val body = client.get(url).bodyAsText()
    require(body.isNotBlank()) { "Metadata response was empty." }
    require(body.toByteArray(Charsets.UTF_8).size <= 32 * 1024 * 1024) {
        "Metadata response exceeded the 32 MB safety limit."
    }
    return body
}

suspend fun fetchMinecraftVersions(): List<MinecraftVersion> {
    val client = versionMetadataClient()
    return try {
        val body = readBoundedMetadata(client, VERSION_MANIFEST_URL, "Mojang version manifest")
        val versions = minecraftJson.parseToJsonElement(body).jsonObject["versions"]?.jsonArray
            ?: error("Mojang version manifest has no versions list")

        versions.mapNotNull { item ->
            val entry = item.jsonObject
            val id = entry["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val type = entry["type"]?.jsonPrimitive?.content ?: "unknown"
            val url = entry["url"]?.jsonPrimitive?.content ?: return@mapNotNull null
            MinecraftVersion(id, type, url)
        }
    } finally {
        client.close()
    }
}

suspend fun fetchMinecraftVersionDetails(version: MinecraftVersion): MinecraftVersionDetails {
    val client = versionMetadataClient()
    return try {
        val body = readBoundedMetadata(client, version.metadataUrl, "Minecraft version metadata")
        val root = minecraftJson.parseToJsonElement(body).jsonObject
        val downloads = root["downloads"]?.jsonObject
        val clientDownload = downloads?.get("client")?.jsonObject
        val javaMajor = root["javaVersion"]?.jsonObject
            ?.get("majorVersion")?.jsonPrimitive?.intOrNull
        val assetIndex = root["assetIndex"]?.jsonObject
            ?.get("id")?.jsonPrimitive?.content
        val libraries = root["libraries"]?.jsonArray?.size ?: 0

        MinecraftVersionDetails(
            id = root["id"]?.jsonPrimitive?.content ?: version.id,
            mainClass = root["mainClass"]?.jsonPrimitive?.content ?: "Not specified",
            javaMajorVersion = javaMajor,
            clientDownloadUrl = clientDownload?.get("url")?.jsonPrimitive?.content,
            clientDownloadSize = clientDownload?.get("size")?.jsonPrimitive?.longOrNull,
            assetIndexId = assetIndex,
            libraryCount = libraries
        )
    } finally {
        client.close()
    }
}
