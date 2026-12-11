package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class JavaRuntimeRelease(
    val version: String,
    val downloadUrl: String,
    val archiveType: String,
    val architecture: String,
    val operatingSystem: String,
    val sha256: String? = null
)

private val runtimeCatalogJson = Json { ignoreUnknownKeys = true }

/**
 * Queries Adoptium's public API for a compatible Temurin runtime package.
 * This only resolves catalog metadata; platform-specific extraction and
 * installation are separate work and are not implied by this result.
 */
suspend fun fetchTemurinRuntimeRelease(
    javaMajorVersion: Int,
    operatingSystem: String,
    architecture: String
): JavaRuntimeRelease {
    require(javaMajorVersion >= 8)
    val os = operatingSystem.lowercase()
    val arch = architecture.lowercase()
    require(os in setOf("windows", "linux", "mac")) { "Unsupported runtime operating system: $operatingSystem" }
    require(arch in setOf("x64", "x86", "aarch64", "arm")) { "Unsupported runtime architecture: $architecture" }

    val url = "https://api.adoptium.net/v3/assets/latest/$javaMajorVersion/hotspot" +
        "?architecture=$arch&image_type=jre&os=$os&vendor=eclipse"
    val http = HttpClient(CIO)
    return try {
        val assets = runtimeCatalogJson.parseToJsonElement(http.get(url).bodyAsText()).jsonArray
        val asset = assets.firstOrNull()?.jsonObject ?: error("No Temurin runtime found for this platform.")
        val packageInfo = asset["binary"]?.jsonObject ?: error("Runtime package metadata is missing.")
        val packageFile = packageInfo["package"]?.jsonObject ?: error("Runtime download metadata is missing.")
        JavaRuntimeRelease(
            version = asset["release_name"]?.jsonPrimitive?.contentOrNull ?: "Java $javaMajorVersion",
            downloadUrl = packageFile["link"]?.jsonPrimitive?.contentOrNull ?: error("Runtime download URL is missing."),
            archiveType = packageFile["name"]?.jsonPrimitive?.contentOrNull?.let { name ->
                when {
                    name.endsWith(".tar.gz", true) -> "tar.gz"
                    name.endsWith(".zip", true) -> "zip"
                    else -> name.substringAfterLast('.', "archive")
                }
            } ?: "archive",
            architecture = arch,
            operatingSystem = os,
            sha256 = packageFile["checksum"]?.jsonPrimitive?.contentOrNull
        )
    } finally {
        http.close()
    }
}
