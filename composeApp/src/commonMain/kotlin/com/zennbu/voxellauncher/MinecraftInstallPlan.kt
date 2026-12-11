package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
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
    architecture: String,
    osVersion: String?,
    features: Map<String, Boolean>
): Boolean {
    if (rules == null) return true
    var allowed = false
    for (ruleElement in rules) {
        val rule = ruleElement.jsonObject
        val os = rule["os"]?.jsonObject
        val osName = os?.get("name")?.jsonPrimitive?.contentOrNull
        val osArch = os?.get("arch")?.jsonPrimitive?.contentOrNull
        val osVersionPattern = os?.get("version")?.jsonPrimitive?.contentOrNull
        val osMatches = (osName == null || osName == targetOs.ruleName) &&
            (osArch == null || runCatching { Regex(osArch).containsMatchIn(architecture) }.getOrDefault(false)) &&
            (osVersionPattern == null || (osVersion != null &&
                runCatching { Regex(osVersionPattern).containsMatchIn(osVersion) }.getOrDefault(false)))
        val requiredFeatures = rule["features"]?.jsonObject
        val featuresMatch = requiredFeatures == null || requiredFeatures.all { (key, value) ->
            (features[key] ?: false) == value.jsonPrimitive.booleanOrNull
        }
        if (osMatches && featuresMatch) {
            allowed = rule["action"]?.jsonPrimitive?.contentOrNull == "allow"
        }
    }
    return allowed
}

private fun mavenArtifact(libraryName: String, baseUrl: String): DownloadArtifact? {
    val coordinate = libraryName.substringBefore('@')
    val extension = libraryName.substringAfter('@', "jar")
    val parts = coordinate.split(':')
    if (parts.size !in 3..4 || parts.any { it.isBlank() }) return null
    val groupPath = parts[0].replace('.', '/')
    val artifact = parts[1]
    val version = parts[2]
    val classifier = parts.getOrNull(3)?.let { "-$it" }.orEmpty()
    val fileName = "$artifact-$version$classifier.$extension"
    val path = "$groupPath/$artifact/$version/$fileName"
    return DownloadArtifact(
        name = libraryName,
        url = baseUrl.trimEnd('/') + "/" + path,
        sha1 = null,
        size = null,
        relativePath = path
    )
}

suspend fun createMinecraftInstallPlan(
    version: MinecraftVersion,
    targetOs: MinecraftTargetOs = MinecraftTargetOs.LINUX,
    architecture: String = "x86_64",
    osVersion: String? = null,
    featureFlags: Map<String, Boolean> = emptyMap(),
    includeNativeLibraries: Boolean = true
): MinecraftInstallPlan {
    require(version.id.matches(Regex("^[A-Za-z0-9._-]{1,128}$"))) { "Minecraft version ID is invalid." }
    require(version.metadataUrl.startsWith("https://", ignoreCase = true)) { "Version metadata must use HTTPS." }
    val http = HttpClient(CIO) {
        expectSuccess = true
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 60_000
            socketTimeoutMillis = 30_000
        }
    }
    return try {
        val metadataBody = http.get(version.metadataUrl).bodyAsText()
        require(metadataBody.isNotBlank() && metadataBody.toByteArray(Charsets.UTF_8).size <= 32 * 1024 * 1024) {
            "Minecraft version metadata was empty or exceeded the 32 MB safety limit."
        }
        val root = installPlanJson.parseToJsonElement(metadataBody).jsonObject
        val metadataId = root["id"]?.jsonPrimitive?.contentOrNull ?: version.id
        require(metadataId == version.id) { "Mojang metadata did not match the selected Minecraft version." }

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

        val clientArtifact = artifact(
            "Minecraft client",
            root["downloads"]?.jsonObject?.get("client")?.jsonObject,
            "versions/${root["id"]?.jsonPrimitive?.contentOrNull ?: version.id}/${root["id"]?.jsonPrimitive?.contentOrNull ?: version.id}.jar"
        )

        val libraries = mutableListOf<DownloadArtifact>()
        val natives = mutableListOf<DownloadArtifact>()
        root["libraries"]?.jsonArray.orEmpty().forEach { item ->
            val library = item.jsonObject
            if (!ruleAllowsLibrary(library["rules"]?.jsonArray, targetOs, architecture, osVersion, featureFlags)) {
                return@forEach
            }

            val libraryName = library["name"]?.jsonPrimitive?.contentOrNull ?: "Library"
            val downloads = library["downloads"]?.jsonObject
            val explicitArtifact = artifact(libraryName, downloads?.get("artifact")?.jsonObject)
            (explicitArtifact ?: mavenArtifact(
                libraryName,
                library["url"]?.jsonPrimitive?.contentOrNull ?: "https://libraries.minecraft.net/"
            ))?.let(libraries::add)

            val nativeKey = when (targetOs) {
                MinecraftTargetOs.WINDOWS -> "natives-windows"
                MinecraftTargetOs.LINUX -> "natives-linux"
                MinecraftTargetOs.OSX -> "natives-osx"
            }
            val nativeTemplate = library["natives"]?.jsonObject
                ?.get(nativeKey)?.jsonPrimitive?.contentOrNull
            if (includeNativeLibraries && nativeTemplate != null) {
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
            assetIndexObject?.get("id")?.jsonPrimitive?.contentOrNull?.let { "assets/indexes/$it.json" }
        )

        val assetObjects = if (assetIndexArtifact != null) {
            require(assetIndexArtifact.url.startsWith("https://", ignoreCase = true)) { "Asset index must use HTTPS." }
            val indexBody = http.get(assetIndexArtifact.url).bodyAsText()
            require(indexBody.isNotBlank() && indexBody.toByteArray(Charsets.UTF_8).size <= 128 * 1024 * 1024) {
                "Minecraft asset index was empty or exceeded the 128 MB safety limit."
            }
            val indexRoot = installPlanJson.parseToJsonElement(indexBody).jsonObject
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
                    relativePath = "assets/objects/$prefix/$hash"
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
