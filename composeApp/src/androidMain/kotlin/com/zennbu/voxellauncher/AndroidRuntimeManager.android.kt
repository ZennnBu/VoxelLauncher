package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

@Composable
actual fun AndroidRuntimeManagerPanel(modifier: Modifier) {
    val catalog = remember { verifiedAndroidArm64RuntimeCatalog() }
    val lwjglPackage = remember { verifiedAndroidLwjglRuntimePackage() }
    val device = remember { readLauncherDeviceDiagnostics() }
    val scope = rememberCoroutineScope()
    var selectedMajor by remember { mutableStateOf(21) }
    var runningJob by remember { mutableStateOf<Job?>(null) }
    var downloaded by remember { mutableStateOf(0L) }
    var total by remember { mutableStateOf(0L) }
    var status by remember { mutableStateOf("Select a Java runtime for this Android device.") }
    var error by remember { mutableStateOf<String?>(null) }
    var smokePassed by remember { mutableStateOf(false) }
    var installedPath by remember { mutableStateOf<String?>(null) }

    var lwjglJob by remember { mutableStateOf<Job?>(null) }
    var lwjglDownloaded by remember { mutableStateOf(0L) }
    var lwjglTotal by remember { mutableStateOf(0L) }
    var lwjglStatus by remember { mutableStateOf("Android game engine runtime is not installed.") }
    var lwjglError by remember { mutableStateOf<String?>(null) }
    var lwjglPath by remember { mutableStateOf<String?>(null) }

    val selected = catalog.firstOrNull { it.javaMajor == selectedMajor }
    val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val lwjglProgress = if (lwjglTotal > 0L) {
        (lwjglDownloaded.toFloat() / lwjglTotal.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val busy = runningJob?.isActive == true
    val lwjglBusy = lwjglJob?.isActive == true
    val arm64 = device.primaryArchitecture in setOf("aarch64", "arm64-v8a", "arm64")

    LaunchedEffect(Unit) {
        val existing = detectJavaRuntime()
        if (existing.available) {
            installedPath = existing.executable?.let { File(it).parentFile?.parentFile?.absolutePath }
            selectedMajor = existing.majorVersion ?: selectedMajor
            smokePassed = true
            status = existing.detail
        }
        val existingLwjgl = File(
            VoxelLauncherApplication.context.filesDir,
            "lwjgl-runtime/3.4.3"
        )
        if (existingLwjgl.isDirectory) {
            lwjglPath = existingLwjgl.absolutePath
            lwjglStatus = "LWJGL 3.4.3 files found. SDL host and native bridge still need integration."
        }
    }

    Column(
        modifier.fillMaxSize().background(Color(0xFF141414), RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(18.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ANDROID JAVA RUNTIME MANAGER", color = Color(0xFFD5A84F), fontSize = 15.sp)
        Text("ARM64 • Private app storage • SHA-256 verified downloads", color = Color(0xFF96918A), fontSize = 10.sp)
        Text("Device ABI: ${device.primaryArchitecture} • Android API ${device.apiLevel ?: "Unknown"}",
            color = Color(0xFFF4F1EA), fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            catalog.forEach { runtime ->
                Button(
                    enabled = !busy && !lwjglBusy && arm64,
                    onClick = { selectedMajor = runtime.javaMajor; error = null; smokePassed = false }
                ) { Text("Java ${runtime.javaMajor}") }
            }
        }
        selected?.let {
            Text("Package: AngelAuraMC Android OpenJDK build • Java ${it.javaMajor}",
                color = Color(0xFFF4F1EA), fontSize = 10.sp)
            Text("Archive: ${it.archiveSizeBytes / 1_000_000} MB • SHA-256 pinned • TAR.XZ",
                color = Color(0xFF96918A), fontSize = 9.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy && !lwjglBusy && selected != null && arm64,
                onClick = {
                    val pkg = selected ?: return@Button
                    error = null
                    status = "Downloading and verifying Java $selectedMajor…"
                    downloaded = 0L
                    total = pkg.archiveSizeBytes
                    smokePassed = false
                    runningJob = scope.launch {
                        try {
                            val result = installAndroidRuntimePackage(
                                runtime = pkg,
                                deviceArchitecture = device.primaryArchitecture,
                                requiredJavaMajor = selectedMajor
                            ) { current, maximum ->
                                downloaded = current
                                total = maximum
                            }
                            installedPath = result.installedDirectory
                            status = "Download verified. Running Java startup test…"
                            val test = validateAndroidRuntimeStartup(File(result.installedDirectory), selectedMajor)
                            smokePassed = test.passed
                            status = test.detail
                            if (!test.passed) error = test.output.ifBlank { test.detail }
                        } catch (failure: kotlinx.coroutines.CancellationException) {
                            status = "Download cancelled. Partial files were discarded."
                            throw failure
                        } catch (failure: Exception) {
                            error = failure.message ?: "Runtime installation failed."
                            status = "Runtime installation failed. You can retry."
                        } finally {
                            runningJob = null
                        }
                    }
                }) { Text(if (busy) "INSTALLING…" else "INSTALL / RETRY") }
            Button(enabled = busy, onClick = { runningJob?.cancel() }) { Text("CANCEL") }
        }
        if (busy || downloaded > 0L) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFFD5A84F),
                trackColor = Color(0xFF302C26)
            )
            Text("${downloaded / 1_000_000} / ${total / 1_000_000} MB",
                color = Color(0xFF96918A), fontSize = 9.sp)
        }
        Text(status, color = if (smokePassed) Color(0xFFD5A84F) else Color(0xFFF4F1EA), fontSize = 10.sp)
        error?.let { Text(it.take(1200), color = Color(0xFFE09A83), fontSize = 9.sp) }
        installedPath?.let { Text("Installed: $it", color = Color(0xFF96918A), fontSize = 8.sp) }
        Text(
            if (smokePassed) "Java startup probe passed and its result is saved. Minecraft still requires the SDL host, native input bridge and renderer launch integration."
            else "A downloaded runtime is not considered validated until its startup test passes.",
            color = Color(0xFF96918A), fontSize = 9.sp
        )

        Spacer(Modifier.height(10.dp))
        Text("ANDROID GAME ENGINE RUNTIME", color = Color(0xFFD5A84F), fontSize = 15.sp)
        Text("LWJGL 3.4.3 • SDL3 3.4.16 • OpenAL Soft 1.25.2 • Vulkan support",
            color = Color(0xFFF4F1EA), fontSize = 10.sp)
        Text("Upstream: Aotium BuildNatives4Android • GPL-3.0-or-later • ARM64 only",
            color = Color(0xFF96918A), fontSize = 9.sp)
        Text("Upstream runtime is documented for Minecraft 26.3. Other game versions, including 26.4, are not yet verified.",
            color = Color(0xFFE0B56C), fontSize = 9.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !busy && !lwjglBusy && arm64,
                onClick = {
                    lwjglError = null
                    lwjglDownloaded = 0L
                    lwjglTotal = lwjglPackage.archiveSizeBytes
                    lwjglStatus = "Downloading verified LWJGL / SDL3 / OpenAL runtime…"
                    lwjglJob = scope.launch {
                        try {
                            val result = installAndroidLwjglRuntime(
                                runtime = lwjglPackage,
                                deviceAbi = device.primaryArchitecture
                            ) { current, maximum ->
                                lwjglDownloaded = current
                                lwjglTotal = maximum
                            }
                            lwjglPath = result.installedDirectory
                            lwjglStatus = "Runtime archive verified and installed. Launcher-side SDL host and libtessera_bridge.so are still missing."
                        } catch (failure: kotlinx.coroutines.CancellationException) {
                            lwjglStatus = "LWJGL download cancelled. Partial files were discarded."
                            throw failure
                        } catch (failure: Exception) {
                            lwjglError = failure.message ?: "LWJGL runtime installation failed."
                            lwjglStatus = "LWJGL runtime installation failed. You can retry."
                        } finally {
                            lwjglJob = null
                        }
                    }
                }
            ) { Text(if (lwjglBusy) "INSTALLING…" else "INSTALL LWJGL RUNTIME") }
            Button(enabled = lwjglBusy, onClick = { lwjglJob?.cancel() }) { Text("CANCEL") }
        }
        if (lwjglBusy || lwjglDownloaded > 0L) {
            LinearProgressIndicator(
                progress = { lwjglProgress },
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFFD5A84F),
                trackColor = Color(0xFF302C26)
            )
            Text("${lwjglDownloaded / 1_000_000} / ${lwjglTotal / 1_000_000} MB",
                color = Color(0xFF96918A), fontSize = 9.sp)
        }
        Text(lwjglStatus, color = Color(0xFFF4F1EA), fontSize = 10.sp)
        lwjglError?.let { Text(it.take(1200), color = Color(0xFFE09A83), fontSize = 9.sp) }
        lwjglPath?.let { Text("Installed: $it", color = Color(0xFF96918A), fontSize = 8.sp) }
        Text(
            "This installs verified Java bindings and native libraries. SDL3 Activity, Vulkan swapchain and OpenAL playback smoke tests are now available below. Minecraft still needs the embedded game JVM and its LWJGL window/input lifecycle connected before PLAY can be enabled.",
            color = Color(0xFF96918A), fontSize = 9.sp
        )
        Spacer(Modifier.height(10.dp))
        AndroidNativeDiagnosticsPanel()
    }
}
