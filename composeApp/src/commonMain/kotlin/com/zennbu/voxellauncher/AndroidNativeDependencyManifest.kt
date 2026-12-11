package com.zennbu.voxellauncher

/**
 * Declares native runtime dependency relationships without pretending that a
 * component is available. Package metadata must be supplied by a verified
 * release manifest before any binary can be installed or selected.
 */
data class AndroidNativeDependency(
    val componentId: String,
    val role: AndroidNativeRole,
    val required: Boolean,
    val dependsOn: Set<String> = emptySet(),
    val minimumApi: Int = 26,
    val supportedAbis: Set<String> = setOf("arm64-v8a")
)

data class AndroidNativeDependencyPlan(
    val orderedComponents: List<AndroidNativeDependency>,
    val missingDependencies: List<String>,
    val dependencyCycles: List<String>,
    val unsupportedComponents: List<String>
) {
    val valid: Boolean
        get() = missingDependencies.isEmpty() && dependencyCycles.isEmpty() && unsupportedComponents.isEmpty()
}

fun planAndroidNativeDependencies(
    dependencies: List<AndroidNativeDependency>,
    deviceAbi: String,
    apiLevel: Int
): AndroidNativeDependencyPlan {
    val byId = dependencies.associateBy { it.componentId }
    val missing = mutableListOf<String>()
    val unsupported = mutableListOf<String>()
    dependencies.forEach { dependency ->
        dependency.dependsOn.filterNot { it in byId }.forEach {
            missing += "${dependency.componentId} requires missing component $it"
        }
        if (apiLevel < dependency.minimumApi ||
            normalizeAndroidAbi(deviceAbi) !in dependency.supportedAbis.map(::normalizeAndroidAbi)) {
            unsupported += "${dependency.componentId} is not supported on ABI $deviceAbi / API $apiLevel"
        }
    }

    val ordered = mutableListOf<AndroidNativeDependency>()
    val visiting = mutableSetOf<String>()
    val visited = mutableSetOf<String>()
    val cycles = mutableSetOf<String>()
    fun visit(id: String) {
        if (id in visited) return
        if (!visiting.add(id)) {
            cycles += id
            return
        }
        byId[id]?.dependsOn?.forEach(::visit)
        visiting.remove(id)
        visited += id
        byId[id]?.let(ordered::add)
    }
    dependencies.forEach { visit(it.componentId) }

    return AndroidNativeDependencyPlan(
        orderedComponents = ordered,
        missingDependencies = missing.distinct(),
        dependencyCycles = cycles.toList(),
        unsupportedComponents = unsupported.distinct()
    )
}

fun defaultAndroidNativeDependencyPlan(deviceAbi: String, apiLevel: Int): AndroidNativeDependencyPlan =
    planAndroidNativeDependencies(
        listOf(
            AndroidNativeDependency("android-jvm", AndroidNativeRole.JVM, true),
            AndroidNativeDependency("android-lwjgl", AndroidNativeRole.LWJGL, true, setOf("android-jvm")),
            AndroidNativeDependency("android-glfw-bridge", AndroidNativeRole.GLFW, true, setOf("android-lwjgl")),
            AndroidNativeDependency("android-openal", AndroidNativeRole.OPENAL, true, setOf("android-jvm")),
            AndroidNativeDependency("graphics-backend", AndroidNativeRole.GRAPHICS_TRANSLATION, true, setOf("android-glfw-bridge"))
        ),
        deviceAbi,
        apiLevel
    )
