package com.zennbu.voxellauncher

import kotlinx.serialization.json.*

data class MinecraftLaunchOptions(
    val minimumMemoryMb: Int = 512,
    val maximumMemoryMb: Int = 4096,
    val workingDirectory: String
) {
    init {
        require(minimumMemoryMb >= 512) { "Minimum memory must be at least 512 MB" }
        require(maximumMemoryMb >= minimumMemoryMb) { "Maximum memory must be >= minimum memory" }
    }
}

data class MinecraftAccountSession(
    val username: String,
    val uuid: String,
    val accessToken: String,
    val userType: String = "msa",
    val clientId: String = "",
    val xuid: String = "",
    val refreshToken: String? = null,
    val expiresInSeconds: Long = 0L,
    val userHash: String = ""
)

data class MinecraftLaunchResult(
    val started: Boolean,
    val message: String
)

expect suspend fun platformStartMinecraft(
    javaExecutable: String,
    arguments: List<String>,
    workingDirectory: String
): String

suspend fun launchInstalledMinecraft(
    runtime: JavaRuntimeInfo,
    requiredJavaMajor: Int?,
    metadata: MinecraftLaunchArguments,
    plan: MinecraftInstallPlan,
    options: MinecraftLaunchOptions,
    account: MinecraftAccountSession,
    profileDirectory: String? = null
): MinecraftLaunchResult {
    if (!isJavaRuntimeCompatible(runtime, requiredJavaMajor)) {
        return MinecraftLaunchResult(false, "A compatible Java runtime is required.")
    }
    val executable = runtime.executable
        ?: return MinecraftLaunchResult(false, "Java executable was not detected.")
    if (account.username.isBlank() || account.uuid.isBlank() || account.accessToken.isBlank()) {
        return MinecraftLaunchResult(false, "Sign in with an official Minecraft account before playing.")
    }
    if (metadata.mainClass.isBlank() || metadata.mainClass == "Not specified") {
        return MinecraftLaunchResult(false, "Minecraft main class is missing.")
    }

    val separator = if (detectLauncherPlatform().targetOs == MinecraftTargetOs.WINDOWS) ";" else ":"
    val selectedProfileDirectory = profileDirectory
        ?: resolveActiveProfileDirectory("${defaultMinecraftDirectory()}/profiles")
    val gameDirectory = selectedProfileDirectory ?: options.workingDirectory
    if (selectedProfileDirectory != null) {
        require(platformDirectoryExists(selectedProfileDirectory)) { "Selected profile directory does not exist." }
    }
    val selectedMetadata = if (selectedProfileDirectory != null) {
        val manifest = kotlinx.serialization.json.Json.parseToJsonElement(
            platformReadTextFile("$selectedProfileDirectory/.voxel-profile.json")
        ).jsonObject
        val profileGameVersion = manifest["gameVersion"]?.jsonPrimitive?.contentOrNull
        require(profileGameVersion == plan.versionId) {
            "Active profile targets Minecraft ${profileGameVersion ?: "unknown"}, but ${plan.versionId} is selected."
        }
        val declaredLoaders = manifest["loaders"]?.jsonArray.orEmpty()
        when (manifest["loaderInstallStatus"]?.jsonPrimitive?.contentOrNull) {
            "fabric-installed" -> mergeInstalledFabricProfile(metadata, selectedProfileDirectory)
            "forge-installed" -> mergeInstalledForgeProfile(metadata, selectedProfileDirectory)
            else -> {
                require(declaredLoaders.isEmpty()) {
                    "This profile requires Fabric/Forge. Complete its loader installation before launching."
                }
                metadata
            }
        }
    } else metadata
    val clientPath = "${options.workingDirectory}/versions/${plan.versionId}/${plan.versionId}.jar"
    val prepared = prepareMinecraftLaunch(
        selectedMetadata,
        plan,
        MinecraftLaunchContext(
            gameDirectory = gameDirectory,
            assetsDirectory = "${options.workingDirectory}/assets",
            librariesDirectory = "${options.workingDirectory}/libraries",
            nativesDirectory = "${options.workingDirectory}/versions/${plan.versionId}/natives",
            clientJarPath = clientPath,
            username = account.username,
            uuid = account.uuid,
            accessToken = account.accessToken,
            classpathSeparator = separator,
            userType = account.userType,
            clientId = account.clientId,
            xuid = account.xuid
        ),
        minimumMemoryMb = options.minimumMemoryMb,
        maximumMemoryMb = options.maximumMemoryMb
    )
    if (prepared.unresolvedPlaceholders.isNotEmpty()) {
        return MinecraftLaunchResult(
            false,
            "Missing launch values: ${prepared.unresolvedPlaceholders.joinToString()}"
        )
    }
    val expectedMin = "-Xms${options.minimumMemoryMb}M"
    val expectedMax = "-Xmx${options.maximumMemoryMb}M"
    if (expectedMin !in prepared.jvmArguments || expectedMax !in prepared.jvmArguments) {
        return MinecraftLaunchResult(false, "RAM allocation did not match the selected launcher settings.")
    }

    val jvm = prepared.jvmArguments.toMutableList()
    if (jvm.none { it.startsWith("-Xms") }) jvm.add("-Xms${options.minimumMemoryMb}M")
    if (jvm.none { it.startsWith("-Xmx") }) jvm.add("-Xmx${options.maximumMemoryMb}M")
    if (jvm.none { it == "-cp" || it == "-classpath" }) {
        jvm.add("-cp")
        jvm.add(prepared.classpathEntries.joinToString(separator))
    }
    val command = jvm + prepared.mainClass + prepared.gameArguments
    return try {
        val detail = platformStartMinecraft(executable, command, gameDirectory)
        MinecraftLaunchResult(true, detail)
    } catch (error: Exception) {
        MinecraftLaunchResult(false, error.message ?: "Could not start Minecraft.")
    }
}
