package com.zennbu.voxellauncher

data class AndroidGameReadiness(
    val ready: Boolean,
    val dependencyPlan: AndroidNativeDependencyPlan,
    val nativeReport: NativeCompatibilityReport,
    val blockers: List<String>
)

/**
 * Consolidates Android ABI/API dependency planning and binary verification.
 * With no Android LWJGL/GLFW/OpenAL packages in this repository, readiness
 * correctly remains blocked rather than pretending desktop natives will work.
 */
fun assessAndroidGameReadiness(
    deviceAbi: String,
    apiLevel: Int,
    artifacts: List<AndroidNativeArtifact>
): AndroidGameReadiness {
    val plan = defaultAndroidNativeDependencyPlan(deviceAbi, apiLevel)
    val report = assessAndroidNativeArtifacts(artifacts, deviceAbi)
    val blockers = buildList {
        if (!plan.valid) {
            addAll(plan.missingDependencies)
            addAll(plan.dependencyCycles.map { "Native dependency cycle at $it" })
            addAll(plan.unsupportedComponents)
        }
        if (!report.compatible) {
            addAll(report.missingComponents.map { "Missing native component: $it" })
            addAll(report.rejectedComponents)
        }
    }.distinct()
    return AndroidGameReadiness(blockers.isEmpty(), plan, report, blockers)
}
