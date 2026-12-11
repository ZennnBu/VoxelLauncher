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
    val usesModernArgumentFormat: Boolean,
    val additionalClasspathEntries: List<String> = emptyList()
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


/** Merges the official Fabric profile's entry point, JVM/game arguments and downloaded libraries. */
suspend fun mergeInstalledFabricProfile(
    base: MinecraftLaunchArguments,
    profileDirectory: String,
    platform: LauncherPlatform = detectLauncherPlatform()
): MinecraftLaunchArguments {
    val profilePath = "$profileDirectory/loader/fabric/fabric-profile.json"
    val root = launchArgumentJson.parseToJsonElement(platformReadTextFile(profilePath)).jsonObject
    val fabricMainClass = root["mainClass"]?.jsonPrimitive?.contentOrNull
        ?: error("Installed Fabric profile has no main class.")
    val libraries = root["libraries"]?.jsonArray.orEmpty().mapNotNull { element ->
        val library = element.jsonObject
        val coordinate = library["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val parts = coordinate.substringBefore('@').split(":")
        if (parts.size !in 3..4) return@mapNotNull null
        val group = parts[0].replace('.', '/')
        val artifact = parts[1]
        val version = parts[2]
        val classifier = parts.getOrNull(3)?.let { "-$it" }.orEmpty()
        val extension = coordinate.substringAfter('@', "jar")
        "$profileDirectory/libraries/$group/$artifact/$version/$artifact-$version$classifier.$extension"
    }
    val args = root["arguments"]?.jsonObject
    val fabricJvm = parseArgumentSection(args?.get("jvm")?.jsonArray, platform)
    val fabricGame = parseArgumentSection(args?.get("game")?.jsonArray, platform)
    return base.copy(
        mainClass = fabricMainClass,
        jvmArguments = base.jvmArguments + fabricJvm,
        gameArguments = base.gameArguments + fabricGame,
        additionalClasspathEntries = base.additionalClasspathEntries + libraries
    )
}

/** Resolves the selected profile's isolated game directory, falling back to the global instance. */
suspend fun resolveActiveProfileDirectory(profilesRoot: String): String? {
    val id = runCatching { platformReadTextFile("$profilesRoot/active-profile.txt").trim() }.getOrDefault("")
    if (!id.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))) return null
    val directory = "$profilesRoot/$id"
    if (!platformDirectoryExists(directory)) return null
    val manifest = launchArgumentJson.parseToJsonElement(
        platformReadTextFile("$directory/.voxel-profile.json")
    ).jsonObject
    require(manifest["profileId"]?.jsonPrimitive?.contentOrNull == id) {
        "Active profile manifest does not match the selected profile."
    }
    return directory
}


/** Merges the locally generated Forge client profile into the selected Minecraft launch metadata. */
suspend fun mergeInstalledForgeProfile(
    base: MinecraftLaunchArguments,
    profileDirectory: String,
    platform: LauncherPlatform = detectLauncherPlatform()
): MinecraftLaunchArguments {
    val versionsDirectory = "$profileDirectory/versions"
    val versionFolders = platformListDirectories(versionsDirectory)
    require(versionFolders.isNotEmpty()) { "Forge installer did not create a version profile." }
    val selected = versionFolders.firstOrNull { folder ->
        platformDirectoryExists("$versionsDirectory/$folder") &&
            runCatching { platformReadTextFile("$versionsDirectory/$folder/$folder.json") }.isSuccess
    } ?: error("Forge version JSON was not found after installer execution.")
    val root = launchArgumentJson.parseToJsonElement(
        platformReadTextFile("$versionsDirectory/$selected/$selected.json")
    ).jsonObject
    val forgeMainClass = root["mainClass"]?.jsonPrimitive?.contentOrNull ?: base.mainClass
    val libraries = root["libraries"]?.jsonArray.orEmpty().mapNotNull { element ->
        val coordinate = element.jsonObject["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val parts = coordinate.substringBefore('@').split(":")
        if (parts.size !in 3..4) return@mapNotNull null
        val group = parts[0].replace('.', '/')
        val artifact = parts[1]
        val version = parts[2]
        val classifier = parts.getOrNull(3)?.let { "-$it" }.orEmpty()
        val extension = coordinate.substringAfter('@', "jar")
        "$profileDirectory/libraries/$group/$artifact/$version/$artifact-$version$classifier.$extension"
    }
    val arguments = root["arguments"]?.jsonObject
    val forgeJvm = parseArgumentSection(arguments?.get("jvm")?.jsonArray, platform)
    val forgeGame = parseArgumentSection(arguments?.get("game")?.jsonArray, platform)
    val legacyGame = root["minecraftArguments"]?.jsonPrimitive?.contentOrNull?.let(::splitLegacyArguments).orEmpty()
    return base.copy(
        mainClass = forgeMainClass,
        jvmArguments = base.jvmArguments + forgeJvm,
        gameArguments = base.gameArguments + forgeGame + legacyGame,
        additionalClasspathEntries = base.additionalClasspathEntries + libraries
    )
}
