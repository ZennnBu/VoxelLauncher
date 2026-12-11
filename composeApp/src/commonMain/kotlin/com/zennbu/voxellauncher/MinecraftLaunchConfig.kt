package com.zennbu.voxellauncher

data class MinecraftLaunchContext(
    val gameDirectory: String,
    val assetsDirectory: String,
    val librariesDirectory: String,
    val nativesDirectory: String,
    val clientJarPath: String,
    val username: String,
    val uuid: String,
    val accessToken: String,
    val classpathSeparator: String = ":",
    val userType: String = "msa",
    val versionType: String = "VoxelLauncher",
    val clientId: String = "",
    val xuid: String = ""
)

data class PreparedMinecraftLaunch(
    val mainClass: String,
    val jvmArguments: List<String>,
    val gameArguments: List<String>,
    val classpathEntries: List<String>,
    val unresolvedPlaceholders: Set<String>
)

private val launchPlaceholder = Regex("\\$\\{([^}]+)}")

/**
 * Resolves Mojang metadata placeholders after a valid account session,
 * installed file paths and Java runtime have been supplied by the launcher.
 * This function does not create credentials or bypass authentication.
 */
fun prepareMinecraftLaunch(
    metadata: MinecraftLaunchArguments,
    plan: MinecraftInstallPlan,
    context: MinecraftLaunchContext,
    minimumMemoryMb: Int = 512,
    maximumMemoryMb: Int = 4096
): PreparedMinecraftLaunch {
    val classpathEntries = plan.libraries.mapNotNull { it.relativePath }.map { path ->
        context.librariesDirectory.trimEnd('/', '\\\\') + "/" + path
    } + metadata.additionalClasspathEntries + context.clientJarPath

    val replacements = mapOf(
        "auth_player_name" to context.username,
        "version_name" to metadata.versionId,
        "game_directory" to context.gameDirectory,
        "assets_root" to context.assetsDirectory,
        "assets_index_name" to (plan.assetIndex?.relativePath?.substringAfterLast('/') ?: ""),
        "auth_uuid" to context.uuid,
        "auth_access_token" to context.accessToken,
        "user_type" to context.userType,
        "version_type" to context.versionType,
        "clientid" to context.clientId,
        "auth_xuid" to context.xuid,
        "user_properties" to "{}",
        "classpath" to classpathEntries.joinToString(context.classpathSeparator),
        "natives_directory" to context.nativesDirectory,
        "launcher_name" to "VoxelLauncher",
        "launcher_version" to "0.1.0"
    )

    val allTemplates = metadata.jvmArguments + metadata.gameArguments
    val unresolved = allTemplates.flatMap { template ->
        launchPlaceholder.findAll(template).map { it.groupValues[1] }.toList()
    }.filterNot { it in replacements }.toSet()

    fun resolve(argument: String): String = launchPlaceholder.replace(argument) { match ->
        replacements[match.groupValues[1]] ?: match.value
    }

    val safeMinimum = minimumMemoryMb.coerceAtLeast(512)
    val safeMaximum = maximumMemoryMb.coerceAtLeast(safeMinimum)
    val configuredJvmArguments = metadata.jvmArguments.filterNot { it.startsWith("-Xms") || it.startsWith("-Xmx") } +
        listOf("-Xms${safeMinimum}M", "-Xmx${safeMaximum}M")

    return PreparedMinecraftLaunch(
        mainClass = metadata.mainClass,
        jvmArguments = configuredJvmArguments.map(::resolve),
        gameArguments = metadata.gameArguments.map(::resolve),
        classpathEntries = classpathEntries,
        unresolvedPlaceholders = unresolved
    )
}
