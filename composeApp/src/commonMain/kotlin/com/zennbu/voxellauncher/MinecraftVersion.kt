package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class MinecraftVersion(val id: String, val type: String)

private const val VERSION_MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

suspend fun fetchMinecraftVersions(): List<MinecraftVersion> {
    val client = HttpClient(CIO)
    return try {
        val body = client.get(VERSION_MANIFEST_URL).bodyAsText()
        val versions = Json.parseToJsonElement(body).jsonObject["versions"]?.jsonArray
            ?: error("Mojang version manifest has no versions list")
        versions.mapNotNull { item ->
            val entry = item.jsonObject
            val id = entry["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val type = entry["type"]?.jsonPrimitive?.content ?: "unknown"
            MinecraftVersion(id, type)
        }
    } finally {
        client.close()
    }
}
