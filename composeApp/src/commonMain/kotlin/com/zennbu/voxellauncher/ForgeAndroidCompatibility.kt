package com.zennbu.voxellauncher

data class ForgeAndroidCompatibility(
    val minecraftVersion: String,
    val forgeVersion: String,
    val installerArtifactAvailable: Boolean,
    val androidInstallerExecutionSupported: Boolean,
    val runtimeMajorAvailable: Boolean,
    val compatible: Boolean,
    val blockers: List<String>,
    val notes: List<String>
)

/**
 * Conservative capability decision: published Maven metadata is not proof
 * that Forge's installer or its dependency graph runs on Android.
 */
fun assessForgeAndroidCompatibility(
    minecraftVersion: String,
    forgeVersion: String,
    installerArtifactAvailable: Boolean,
    androidInstallerExecutionSupported: Boolean,
    runtimeMajorAvailable: Boolean
): ForgeAndroidCompatibility {
    val blockers = mutableListOf<String>()
    val notes = mutableListOf<String>()
    if (!installerArtifactAvailable) blockers += "Forge installer artifact is not available."
    if (!androidInstallerExecutionSupported) blockers += "Forge installer execution on Android is not implemented."
    if (!runtimeMajorAvailable) blockers += "A compatible Android Java runtime is not validated."
    notes += "Forge compatibility must be confirmed per Minecraft version and installer dependency set."
    notes += "A successful desktop Forge install does not establish Android compatibility."
    return ForgeAndroidCompatibility(
        minecraftVersion, forgeVersion, installerArtifactAvailable,
        androidInstallerExecutionSupported, runtimeMajorAvailable,
        blockers.isEmpty(), blockers, notes
    )
}
