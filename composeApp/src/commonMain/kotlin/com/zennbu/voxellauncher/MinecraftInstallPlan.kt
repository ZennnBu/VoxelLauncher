package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class DownloadArtifact(
    val name: String,
    val url: String,
    val sha1: String?,
    val size: Long?,
    val relativePath: String?
)

data class MinecraftInstallPlan(
    val versionId: String,
    val mainClass: String,
    val javaMajorVersion: Int?,
    val client: DownloadArtifact?,
    val libraries: List<DownloadArtifact>,
    val assetIndex: DownloadArtifact?,
    val assetObjects: List<DownloadArtifact>,
    val totalKnownBytes: Long
) {
    val plannedFileCount: Int
        get() = (if (client != null) 1 else 0) + libraries.size +
            (if (assetIndex != null) 1 else 0) + assetObjects.size
}

private val installPlanJson = Json { ignoreUnknownKeys = true }

suspend fun createMinecraftInstallPlan(version: MinecraftVersion): MinecraftInstallPlan {
    val http = HttpClient(CIO)
    return try {
        val root = installPlanJson.parseToJsonElement(
            http.get(version.metadataUrl).bodyAsText()
        ).jsonObject

        fun artifact(name: String, json: JsonObject?, path: String? = null): DownloadArtifact? {
            if (json == null) return null
            val url = json["url"]?.jsonPrimitive?.contentOrNull ?: return null
            return DownloadArtifact(
                name = name,
                url = url,
                sha1 = json["sha1"]?.jsonPrimitive?.contentOrNull,
                size = json["size"]?.jsonPrimitive?.longOrNull,
                relativePath = path ?: json["path"]?.jsonPrimitive?.contentOrNull
            )
        }

        val clientArtifact = artifact("Minecraft client", root["downloads"]?.jsonObject
            ?.get("client")?.jsonObject)

        val libraryArtifacts = root["libraries"]?.jsonArray.orEmpty().mapNotNull { item ->
            val library = item.jsonObject
            val downloads = library["downloads"]?.jsonObject
            val libraryName = library["name"]?.jsonPrimitive?.contentOrNull ?: "Library"
            artifact(libraryName, downloads?.get("artifact")?.jsonObject)
        }

        val assetIndexObject = root["assetIndex"]?.jsonObject
        val assetIndexArtifact = artifact(
            "Asset index",
            assetIndexObject,
            assetIndexObject?.get("id")?.jsonPrimitive?.contentOrNull?.let { "indexes/$it.json" }
        )

        val assetObjects = if (assetIndexArtifact != null) {
            val indexRoot = installPlanJson.parseToJsonElement(
                http.get(assetIndexArtifact.url).bodyAsText()
            ).jsonObject
            indexRoot["objects"]?.jsonObject?.mapNotNull { (assetName, value) ->
                val objectData = value.jsonObject
                val hash = objectData["hash"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val size = objectData["size"]?.jsonPrimitive?.longOrNull
                val prefix = hash.take(2)
                DownloadArtifact(
                    name = assetName,
                    url = "https://resources.download.minecraft.net/$prefix/$hash",
                    sha1 = hash,
                    size = size,
                    relativePath = "objects/$prefix/$hash"
                )
            }.orEmpty()
        } else {
            emptyList()
        }

        val javaMajor = root["javaVersion"]?.jsonObject
            ?.get("majorVersion")?.jsonPrimitive?.intOrNull
        val allArtifacts = listOfNotNull(clientArtifact, assetIndexArtifact) +
            libraryArtifacts + assetObjects
        val knownBytes = allArtifacts.sumOf { it.size ?: 0L }

        MinecraftInstallPlan(
            versionId = root["id"]?.jsonPrimitive?.contentOrNull ?: version.id,
            mainClass = root["mainClass"]?.jsonPrimitive?.contentOrNull ?: "Not specified",
            javaMajorVersion = javaMajor,
            client = clientArtifact,
            libraries = libraryArtifacts,
            assetIndex = assetIndexArtifact,
            assetObjects = assetObjects,
            totalKnownBytes = knownBytes
        )
    } finally {
        http.close()
    }
}
