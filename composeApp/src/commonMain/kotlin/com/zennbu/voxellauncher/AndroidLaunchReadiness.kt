package com.zennbu.voxellauncher

/** Combines JVM request validation with the Android native runtime preflight. */
fun validateAndroidGameLaunch(
    request: AndroidJvmLaunchRequest,
    readiness: AndroidGameReadiness
): AndroidLaunchGate {
    val base = validateAndroidJvmLaunchRequest(request)
    val blockers = (base.blockers + readiness.blockers).distinct()
    return AndroidLaunchGate(allowed = base.allowed && readiness.ready, blockers = blockers)
}

/** OpenAL dlopen status is intentionally not called audio-ready until context/playback tests exist. */
data class AndroidAudioBackendStatus(
    val librariesPresent: Boolean,
    val deviceContextTested: Boolean,
    val playbackTested: Boolean,
    val blockers: List<String>
) {
    val ready: Boolean
        get() = librariesPresent && deviceContextTested && playbackTested && blockers.isEmpty()
}
