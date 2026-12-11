package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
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

suspend fun fetchMinecraftVersions(): List<MinecraftVersion> {
    val client = HttpClient(CIO)
    return try {
        val body = client.get(VERSION_MANIFEST_URL).bodyAsText()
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
    val client = HttpClient(CIO)
    return try {
        val body = client.get(version.metadataUrl).bodyAsText()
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
