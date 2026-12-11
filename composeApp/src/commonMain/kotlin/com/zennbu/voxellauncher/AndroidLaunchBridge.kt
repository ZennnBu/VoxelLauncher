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
