package com.zennbu.voxellauncher

expect suspend fun platformVerifyFile(
    path: String,
    expectedSha1: String?,
    expectedSize: Long?
): Boolean

suspend fun verifyMinecraftInstallation(
    plan: MinecraftInstallPlan,
    gameDirectory: String
): List<String> {
    val artifacts = buildList {
        plan.client?.let {
            add(it.copy(relativePath = "versions/${plan.versionId}/${plan.versionId}.jar"))
        }
        addAll(plan.libraries.mapNotNull { item ->
            item.relativePath?.let { item.copy(relativePath = "libraries/$it") }
        })
        addAll(plan.nativeLibraries.mapNotNull { item ->
            item.relativePath?.let { item.copy(relativePath = "libraries/$it") }
        })
        plan.assetIndex?.let { add(it) }
        addAll(plan.assetObjects)
    }.distinctBy { it.relativePath ?: it.url }

    return artifacts.mapNotNull { artifact ->
        val relative = artifact.relativePath ?: return@mapNotNull artifact.name
        val valid = platformVerifyFile(
            "$gameDirectory/$relative",
            artifact.sha1,
            artifact.size
        )
        if (valid) null else artifact.name
    }
}
