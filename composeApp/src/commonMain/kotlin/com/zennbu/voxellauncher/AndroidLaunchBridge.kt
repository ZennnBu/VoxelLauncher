package com.zennbu.voxellauncher

data class AndroidJvmLaunchRequest(
    val javaExecutable: String,
    val workingDirectory: String,
    val jvmArguments: List<String>,
    val mainClass: String,
    val gameArguments: List<String>,
    val libraryDirectory: String,
    val classpath: String,
    val nativesDirectory: String,
    val runtimeStartupValidated: Boolean,
    val nativeCompatibility: NativeCompatibilityReport
)

data class AndroidLaunchGate(
    val allowed: Boolean,
    val blockers: List<String>
)

fun validateAndroidJvmLaunchRequest(request: AndroidJvmLaunchRequest): AndroidLaunchGate {
    val blockers = mutableListOf<String>()
    if (!request.runtimeStartupValidated) blockers += "Android JVM startup has not passed a device smoke test."
    if (!request.nativeCompatibility.compatible) blockers += "Required Android native dependencies are missing or unverified."
    if (request.javaExecutable.isBlank()) blockers += "Java executable path is missing."
    if (request.mainClass.isBlank()) blockers += "Minecraft main class is missing."
    if (request.workingDirectory.isBlank()) blockers += "Game working directory is missing."
    if (request.jvmArguments.any { it.contains("\u0000") } || request.gameArguments.any { it.contains("\u0000") }) {
        blockers += "Launch arguments contain invalid null characters."
    }
    return AndroidLaunchGate(blockers.isEmpty(), blockers)
}

/**
 * Builds Android-specific VM flags after the selected ARM64 runtime has passed
 * its startup probe. Mojang placeholders must already have been resolved.
 */
fun buildAndroidJvmArguments(
    metadataArguments: List<String>,
    minimumMemoryMb: Int,
    maximumMemoryMb: Int,
    gameDirectory: String,
    nativeDirectory: String,
    temporaryDirectory: String
): List<String> {
    require(minimumMemoryMb >= 256)
    require(maximumMemoryMb >= minimumMemoryMb)
    require(gameDirectory.isNotBlank() && nativeDirectory.isNotBlank() && temporaryDirectory.isNotBlank())
    val managed = metadataArguments.filterNot { argument ->
        argument.startsWith("-Xms") ||
            argument.startsWith("-Xmx") ||
            argument.startsWith("-Djava.library.path=") ||
            argument == "-cp" || argument == "-classpath"
    }
    return buildList {
        add("-Xms${minimumMemoryMb}m")
        add("-Xmx${maximumMemoryMb}m")
        add("-Djava.library.path=$nativeDirectory")
        add("-Duser.home=$gameDirectory")
        add("-Djava.io.tmpdir=$temporaryDirectory")
        add("-Dfile.encoding=UTF-8")
        addAll(managed)
    }
}
