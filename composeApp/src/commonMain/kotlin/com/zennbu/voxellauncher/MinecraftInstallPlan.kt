package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

enum class MinecraftTargetOs(val ruleName: String) {
    WINDOWS("windows"),
    LINUX("linux"),
    OSX("osx")
}

data class DownloadArtifact(
    val name: String,
    val url: String,
    val sha1: String?,
    val size: Long?,
    val relativePath: String?,
    val isNative: Boolean = false
)

data class MinecraftInstallPlan(
    val versionId: String,
    val mainClass: String,
    val javaMajorVersion: Int?,
    val client: DownloadArtifact?,
    val libraries: List<DownloadArtifact>,
    val nativeLibraries: List<DownloadArtifact>,
    val assetIndex: DownloadArtifact?,
    val assetObjects: List<DownloadArtifact>,
    val totalKnownBytes: Long
) {
    val plannedFileCount: Int
        get() = (if (client != null) 1 else 0) + libraries.size +
            nativeLibraries.size + (if (assetIndex != null) 1 else 0) + assetObjects.size
}

private val installPlanJson = Json { ignoreUnknownKeys = true }

private fun ruleAllowsLibrary(
    rules: JsonArray?,
    targetOs: MinecraftTargetOs,
    architecture: String
): Boolean {
    if (rules == null) return true
    var allowed = false
    for (ruleElement in rules) {
        val rule = ruleElement.jsonObject
        val os = rule["os"]?.jsonObject
        val osName = os?.get("name")?.jsonPrimitive?.contentOrNull
        val osArch = os?.get("arch")?.jsonPrimitive?.contentOrNull
        val osVersion = os?.get("version")?.jsonPrimitive?.contentOrNull

        val osMatches = (osName == null || osName == targetOs.ruleName) &&
            (osArch == null || runCatching { Regex(osArch).containsMatchIn(architecture) }.getOrDefault(false)) &&
            (osVersion == null)
        val features = rule["features"]?.jsonObject
        val featuresMatch = features == null || features.all { (_, value) ->
            value.jsonPrimitive.booleanOrNull == false
        }

        if (osMatches && featuresMatch) {
            allowed = rule["action"]?.jsonPrimitive?.contentOrNull == "allow"
        }
    }
    return allowed
}

suspend fun createMinecraftInstallPlan(
    version: MinecraftVersion,
    targetOs: MinecraftTargetOs = MinecraftTargetOs.LINUX,
    architecture: String = "x86_64"
): MinecraftInstallPlan {
    val http = HttpClient(CIO)
    return try {
        val root = installPlanJson.parseToJsonElement(
            http.get(version.metadataUrl).bodyAsText()
        ).jsonObject

        fun artifact(name: String, json: JsonObject?, path: String? = null, native: Boolean = false): DownloadArtifact? {
            if (json == null) return null
            val url = json["url"]?.jsonPrimitive?.contentOrNull ?: return null
            return DownloadArtifact(
                name = name,
                url = url,
                sha1 = json["sha1"]?.jsonPrimitive?.contentOrNull,
                size = json["size"]?.jsonPrimitive?.longOrNull,
                relativePath = path ?: json["path"]?.jsonPrimitive?.contentOrNull,
                isNative = native
            )
        }

        val clientArtifact = artifact("Minecraft client", root["downloads"]?.jsonObject
            ?.get("client")?.jsonObject)

        val libraries = mutableListOf<DownloadArtifact>()
        val natives = mutableListOf<DownloadArtifact>()
        root["libraries"]?.jsonArray.orEmpty().forEach { item ->
            val library = item.jsonObject
            if (!ruleAllowsLibrary(library["rules"]?.jsonArray, targetOs, architecture)) {
                return@forEach
            }

            val libraryName = library["name"]?.jsonPrimitive?.contentOrNull ?: "Library"
            val downloads = library["downloads"]?.jsonObject
            artifact(libraryName, downloads?.get("artifact")?.jsonObject)?.let(libraries::add)

            val nativeKey = when (targetOs) {
                MinecraftTargetOs.WINDOWS -> "natives-windows"
                MinecraftTargetOs.LINUX -> "natives-linux"
                MinecraftTargetOs.OSX -> "natives-osx"
            }
            val nativeTemplate = library["natives"]?.jsonObject
                ?.get(nativeKey)?.jsonPrimitive?.contentOrNull
            if (nativeTemplate != null) {
                val archToken = if (architecture.contains("64")) "64" else "32"
                val classifier = nativeTemplate.replace("${'$'}{arch}", archToken)
                artifact(
                    "$libraryName (native)",
                    downloads?.get("classifiers")?.jsonObject?.get(classifier)?.jsonObject,
                    native = true
                )?.let(natives::add)
            }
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
            libraries + natives + assetObjects
        val knownBytes = allArtifacts.sumOf { it.size ?: 0L }

        MinecraftInstallPlan(
            versionId = root["id"]?.jsonPrimitive?.contentOrNull ?: version.id,
            mainClass = root["mainClass"]?.jsonPrimitive?.contentOrNull ?: "Not specified",
            javaMajorVersion = javaMajor,
            client = clientArtifact,
            libraries = libraries,
            nativeLibraries = natives,
            assetIndex = assetIndexArtifact,
            assetObjects = assetObjects,
            totalKnownBytes = knownBytes
        )
    } finally {
        http.close()
    }
}
