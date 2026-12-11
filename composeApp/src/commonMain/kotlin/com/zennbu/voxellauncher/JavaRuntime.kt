package com.zennbu.voxellauncher

data class JavaRuntimeInfo(
    val available: Boolean,
    val version: String?,
    val majorVersion: Int?,
    val executable: String?,
    val detail: String
)

expect fun detectJavaRuntime(): JavaRuntimeInfo
expect fun defaultMinecraftDirectory(): String

fun isJavaRuntimeCompatible(runtime: JavaRuntimeInfo, requiredMajor: Int?): Boolean {
    if (!runtime.available || runtime.majorVersion == null) return false
    return requiredMajor == null || runtime.majorVersion == requiredMajor
}
