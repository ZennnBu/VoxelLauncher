package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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

    val selected = catalog.firstOrNull { it.javaMajor == selectedMajor }
    val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val busy = runningJob?.isActive == true

    LaunchedEffect(Unit) {
        val existing = detectJavaRuntime()
        if (existing.available) {
            installedPath = existing.executable?.let { File(it).parentFile?.parentFile?.absolutePath }
            selectedMajor = existing.majorVersion ?: selectedMajor
            smokePassed = true
            status = existing.detail
        }
    }

    Column(
        modifier.fillMaxSize().background(Color(0xFF141414), RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ANDROID JAVA RUNTIME MANAGER", color = Color(0xFFD5A84F), fontSize = 15.sp)
        Text("ARM64 • Private app storage • SHA-256 verified downloads", color = Color(0xFF96918A), fontSize = 10.sp)
        Text("Device ABI: ${device.primaryArchitecture} • Android API ${device.apiLevel ?: "Unknown"}",
            color = Color(0xFFF4F1EA), fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            catalog.forEach { runtime ->
                Button(
                    enabled = !busy && device.primaryArchitecture in setOf("aarch64", "arm64-v8a"),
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
            Button(enabled = !busy && selected != null && device.primaryArchitecture in setOf("aarch64", "arm64-v8a"),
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
            if (smokePassed) "Java startup probe passed and its result is saved. Minecraft still requires Android LWJGL/GLFW, audio and renderer natives."
            else "A downloaded runtime is not considered validated until its startup test passes.",
            color = Color(0xFF96918A), fontSize = 9.sp
        )
    }
}
