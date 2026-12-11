package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

data class MinecraftLaunchArguments(
    val versionId: String,
    val mainClass: String,
    val jvmArguments: List<String>,
    val gameArguments: List<String>,
    val usesModernArgumentFormat: Boolean
)

private val launchArgumentJson = Json { ignoreUnknownKeys = true }

private fun launchRuleAllows(
    rules: JsonArray?,
    platform: LauncherPlatform
): Boolean {
    if (rules == null) return true
    var allowed = false
    for (element in rules) {
        val rule = element.jsonObject
        val os = rule["os"]?.jsonObject
        val name = os?.get("name")?.jsonPrimitive?.contentOrNull
        val arch = os?.get("arch")?.jsonPrimitive?.contentOrNull
        val matches = (name == null || name == platform.targetOs.ruleName) &&
            (arch == null || runCatching {
                Regex(arch).containsMatchIn(platform.architecture)
            }.getOrDefault(false))
        if (matches) {
            allowed = rule["action"]?.jsonPrimitive?.contentOrNull == "allow"
        }
    }
    return allowed
}

private fun readArgumentValue(value: JsonElement): List<String> = when (value) {
    is JsonPrimitive -> if (value.isString) listOf(value.content) else emptyList()
    is JsonArray -> value.flatMap { item ->
        if (item is JsonPrimitive && item.isString) listOf(item.content) else emptyList()
    }
    else -> emptyList()
}

private fun parseArgumentSection(
    section: JsonArray?,
    platform: LauncherPlatform
): List<String> {
    if (section == null) return emptyList()
    return buildList {
        section.forEach { entry ->
            if (entry is JsonPrimitive) {
                if (entry.isString) add(entry.content)
            } else if (entry is JsonObject) {
                if (launchRuleAllows(entry["rules"]?.jsonArray, platform)) {
                    entry["value"]?.let { addAll(readArgumentValue(it)) }
                }
            }
        }
    }
}

private fun splitLegacyArguments(input: String): List<String> {
    val result = mutableListOf<String>()
    val token = StringBuilder()
    var quote: Char? = null
    var escaped = false
    input.forEach { character ->
        when {
            escaped -> {
                token.append(character)
                escaped = false
            }
            character == '\\' && quote != '\'' -> escaped = true
            quote != null && character == quote -> quote = null
            quote == null && (character == '"' || character == '\'') -> quote = character
            quote == null && character.isWhitespace() -> {
                if (token.isNotEmpty()) {
                    result += token.toString()
                    token.clear()
                }
            }
            else -> token.append(character)
        }
    }
    if (escaped) token.append('\\')
    if (token.isNotEmpty()) result += token.toString()
    return result
}

/**
 * Reads launch argument templates from Mojang metadata.
 * Placeholders such as ${auth_player_name} remain unresolved until
 * a legitimate account session and the runtime launcher are connected.
 */
suspend fun fetchMinecraftLaunchArguments(
    version: MinecraftVersion,
    platform: LauncherPlatform = detectLauncherPlatform()
): MinecraftLaunchArguments {
    val http = HttpClient(CIO)
    return try {
        val root = launchArgumentJson.parseToJsonElement(
            http.get(version.metadataUrl).bodyAsText()
        ).jsonObject
        val arguments = root["arguments"]?.jsonObject
        val modern = arguments != null
        val jvm = if (modern) {
            parseArgumentSection(arguments?.get("jvm")?.jsonArray, platform)
        } else {
            emptyList()
        }
        val game = if (modern) {
            parseArgumentSection(arguments?.get("game")?.jsonArray, platform)
        } else {
            splitLegacyArguments(root["minecraftArguments"]?.jsonPrimitive?.contentOrNull.orEmpty())
        }

        MinecraftLaunchArguments(
            versionId = root["id"]?.jsonPrimitive?.contentOrNull ?: version.id,
            mainClass = root["mainClass"]?.jsonPrimitive?.contentOrNull ?: "Not specified",
            jvmArguments = jvm,
            gameArguments = game,
            usesModernArgumentFormat = modern
        )
    } finally {
        http.close()
    }
}
