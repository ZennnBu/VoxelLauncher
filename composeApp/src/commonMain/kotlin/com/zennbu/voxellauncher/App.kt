package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val Background = Color(0xFF090909)
private val Panel = Color(0xFF141414)
private val PanelAlt = Color(0xFF1B1A18)
private val Gold = Color(0xFFD5A84F)
private val White = Color(0xFFF4F1EA)
private val Muted = Color(0xFF96918A)

@Composable
fun App() {
    var minimumMemoryMb by remember { mutableStateOf(512f) }
    var maximumMemoryMb by remember { mutableStateOf(4096f) }
    var selectedSection by remember { mutableStateOf("Overview") }
    var selectedRenderer by remember { mutableStateOf("Auto") }
    var microsoftClientId by remember { mutableStateOf("") }
    var accountSession by remember { mutableStateOf<MinecraftAccountSession?>(null) }
    var accountStatus by remember { mutableStateOf("Not signed in") }
    var requiredJavaMajor by remember { mutableStateOf<Int?>(null) }
    var runtimeRevision by remember { mutableStateOf(0) }
    var preferencesLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { platformReadLauncherPreferences() }.getOrNull()?.let { saved ->
            val values = saved.lineSequence().mapNotNull { line ->
                val split = line.split("=", limit = 2)
                if (split.size == 2) split[0].trim() to split[1].trim() else null
            }.toMap()
            minimumMemoryMb = (values["minimumMemoryMb"]?.toFloatOrNull() ?: 512f).coerceIn(512f, 8192f)
            maximumMemoryMb = (values["maximumMemoryMb"]?.toFloatOrNull() ?: 4096f).coerceIn(1024f, 16384f).coerceAtLeast(minimumMemoryMb)
            selectedRenderer = values["renderer"]?.takeIf { it in listOf("Auto", "Holy GL4ES", "LTW", "Freedreno", "Zink", "Turnip") } ?: "Auto"
            microsoftClientId = values["microsoftClientId"].orEmpty()
        }
        preferencesLoaded = true
    }
    LaunchedEffect(minimumMemoryMb, maximumMemoryMb, selectedRenderer, microsoftClientId, preferencesLoaded) {
        if (preferencesLoaded) runCatching {
            platformWriteLauncherPreferences("minimumMemoryMb=$minimumMemoryMb\nmaximumMemoryMb=$maximumMemoryMb\nrenderer=$selectedRenderer\nmicrosoftClientId=$microsoftClientId\n")
        }
    }
    LaunchedEffect(preferencesLoaded, microsoftClientId) {
        if (preferencesLoaded && microsoftClientId.isNotBlank() && accountSession == null) {
            accountStatus = "Restoring secure Microsoft session…"
            runCatching { refreshStoredMinecraftSession(microsoftClientId, "primary").copy(clientId = microsoftClientId) }
                .onSuccess { accountSession = it; accountStatus = "Signed in as ${it.username}" }
                .onFailure { accountStatus = it.message ?: "Saved session could not be restored." }
        }
    }
    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = Background) {
            Row(Modifier.fillMaxSize().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Sidebar(selectedSection) { selectedSection = it }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Header()
                    when (selectedSection) {
                        "Mods" -> ModrinthLibraryScreen(ModrinthContentType.MOD)
                        "Modpacks" -> ModrinthLibraryScreen(ModrinthContentType.MODPACK)
                        "Resource Packs" -> ModrinthLibraryScreen(ModrinthContentType.RESOURCE_PACK)
                        "Installed" -> InstalledContentScreen()
                        "Profiles" -> ModpackProfilesScreen(Modifier.weight(1f).fillMaxWidth())
                        "Account" -> AccountScreen(
                            Modifier.weight(1f).fillMaxWidth(), microsoftClientId, { microsoftClientId = it },
                            accountSession, accountStatus, { session -> accountSession = session; accountStatus = session?.let { "Signed in as ${it.username}" } ?: "Signed out" }
                        )
                        "Versions" -> VersionBrowserScreen(Modifier.weight(1f).fillMaxWidth())
                        "Runtime Manager" -> AndroidRuntimeManagerPanel(Modifier.weight(1f).fillMaxWidth())
                        "Diagnostics" -> AndroidCrashDiagnosticsPanel(Modifier.weight(1f).fillMaxWidth())
                        "Settings" -> SettingsPanel(
                            Modifier.weight(1f).fillMaxWidth(),
                            minimumMemoryMb, maximumMemoryMb,
                            { minimumMemoryMb = it }, { maximumMemoryMb = it }, selectedRenderer, { selectedRenderer = it }, requiredJavaMajor,
                            { runtimeRevision++ }
                        )
                        else -> Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            GamePanel(Modifier.weight(1f).fillMaxHeight(), minimumMemoryMb.toInt(), maximumMemoryMb.toInt(), accountSession, runtimeRevision) { requiredJavaMajor = it }
                            SettingsPanel(Modifier.width(270.dp).fillMaxHeight(), minimumMemoryMb, maximumMemoryMb,
                                { minimumMemoryMb = it }, { maximumMemoryMb = it }, selectedRenderer, { selectedRenderer = it }, requiredJavaMajor,
                                { runtimeRevision++ })
                        }
                    }
                    Footer()
                }
            }
        }
    }
}

@Composable
private fun VersionBrowserScreen(modifier: Modifier = Modifier) {
    var versions by remember { mutableStateOf<List<MinecraftVersion>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            try { versions = fetchMinecraftVersions() }
            catch (e: Exception) { error = e.message ?: "Could not load Mojang versions." }
            finally { loading = false }
        }
    }
    LaunchedEffect(Unit) { refresh() }
    val visible = versions.filter { version ->
        (filter == "All" || version.type.equals(filter, true)) &&
            version.id.contains(query.trim(), ignoreCase = true)
    }
    Column(modifier.background(Panel, RoundedCornerShape(18.dp))
        .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("MINECRAFT VERSIONS", color = Gold, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Text("Browse official versions from Mojang's manifest.", color = Muted, fontSize = 11.sp)
        androidx.compose.material3.OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Search version ID") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "release", "snapshot").forEach { option ->
                val selected = filter == option
                Text(option.uppercase(), color = if (selected) Background else White,
                    modifier = Modifier.background(if (selected) Gold else PanelAlt, RoundedCornerShape(8.dp))
                        .clickable { filter = option }.padding(horizontal = 13.dp, vertical = 8.dp),
                    fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Text("REFRESH", color = Gold, modifier = Modifier.clickable { refresh() }.padding(8.dp), fontSize = 9.sp)
        }
        error?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
        Text(if (loading) "Loading Mojang manifest…" else "${visible.size} versions shown • ${versions.size} total",
            color = Muted, fontSize = 9.sp)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(visible, key = { it.id }) { version ->
                Row(Modifier.fillMaxWidth().background(PanelAlt, RoundedCornerShape(9.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(version.id, color = White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(version.type.uppercase(), color = Muted, fontSize = 9.sp)
                    }
                    Text("MOJANG", color = Gold, fontSize = 8.sp, letterSpacing = 1.sp)
                }
            }
        }
    }
}

@Composable
private fun Sidebar(selectedSection: String, onSelect: (String) -> Unit) {
    Column(Modifier.width(190.dp).fillMaxHeight().background(Panel, RoundedCornerShape(18.dp))
        .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("VOXEL", color = Gold, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("JAVA LAUNCHER", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                NavItem("Overview", selectedSection == "Overview") { onSelect("Overview") }
                NavItem("Mods", selectedSection == "Mods") { onSelect("Mods") }
                NavItem("Modpacks", selectedSection == "Modpacks") { onSelect("Modpacks") }
                NavItem("Resource Packs", selectedSection == "Resource Packs") { onSelect("Resource Packs") }
                NavItem("Installed", selectedSection == "Installed") { onSelect("Installed") }
                NavItem("Profiles", selectedSection == "Profiles") { onSelect("Profiles") }
                NavItem("Account", selectedSection == "Account") { onSelect("Account") }
                NavItem("Versions", selectedSection == "Versions") { onSelect("Versions") }
                NavItem("Runtime Manager", selectedSection == "Runtime Manager") { onSelect("Runtime Manager") }
                NavItem("Diagnostics", selectedSection == "Diagnostics") { onSelect("Diagnostics") }
                NavItem("Settings", selectedSection == "Settings") { onSelect("Settings") }
            }
        }
        Text("JAVA EDITION", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean = false, onClick: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(if (selected) PanelAlt else Color.Transparent, RoundedCornerShape(10.dp))
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selected) {
            Box(Modifier.width(3.dp).height(17.dp).background(Gold, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(9.dp))
        }
        Text(label, color = if (selected) White else Muted, fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun Header() {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("GAME DASHBOARD", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Your Java world starts here.", color = Muted, fontSize = 11.sp)
        }
        Text("VOXEL LAUNCHER  •  0.1.0", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun GamePanel(modifier: Modifier = Modifier, minimumMemoryMb: Int, maximumMemoryMb: Int, accountSession: MinecraftAccountSession?, runtimeRevision: Int, onRequiredJavaMajorChange: (Int?) -> Unit) {
    var versions by remember { mutableStateOf<List<MinecraftVersion>>(emptyList()) }
    var selectedVersion by remember { mutableStateOf<MinecraftVersion?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var versionDetails by remember { mutableStateOf<MinecraftVersionDetails?>(null) }
    var detailsLoading by remember { mutableStateOf(false) }
    var detailsError by remember { mutableStateOf(false) }
    var installPlan by remember { mutableStateOf<MinecraftInstallPlan?>(null) }
    var planLoading by remember { mutableStateOf(false) }
    var planError by remember { mutableStateOf<String?>(null) }
    var launchArguments by remember { mutableStateOf<MinecraftLaunchArguments?>(null) }
    var installing by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf<DownloadProgress?>(null) }
    var installMessage by remember { mutableStateOf<String?>(null) }
    var installError by remember { mutableStateOf<String?>(null) }
    var verificationRunning by remember { mutableStateOf(false) }
    var verificationMessage by remember { mutableStateOf<String?>(null) }
    var verificationError by remember { mutableStateOf<String?>(null) }
    var launchBusy by remember { mutableStateOf(false) }
    var launchMessage by remember { mutableStateOf<String?>(null) }
    var launchError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val launcherPlatform = remember { detectLauncherPlatform() }
    val javaRuntime = remember(runtimeRevision) { detectJavaRuntime() }

    fun refreshVersions() {
        scope.launch {
            loading = true
            errorMessage = null
            try {
                versions = fetchMinecraftVersions()
                if (selectedVersion == null) {
                    val activeProfileVersion = runCatching {
                        val profile = resolveActiveProfileDirectory("${defaultMinecraftDirectory()}/profiles")
                            ?: return@runCatching null
                        Json.parseToJsonElement(platformReadTextFile("$profile/.voxel-profile.json"))
                            .jsonObject["gameVersion"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull()
                    selectedVersion = versions.firstOrNull { it.id == activeProfileVersion }
                        ?: versions.firstOrNull { it.type == "release" }
                }
            } catch (_: Exception) {
                errorMessage = "Could not load Mojang version list. Check internet and retry."
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(Unit) { refreshVersions() }
    LaunchedEffect(selectedVersion?.id) {
        val current = selectedVersion
        versionDetails = null
        detailsError = false
        if (current != null) {
            detailsLoading = true
            try {
                versionDetails = fetchMinecraftVersionDetails(current)
            } catch (_: Exception) {
                detailsError = true
            } finally {
                detailsLoading = false
            }
        }
    }
    LaunchedEffect(installPlan?.javaMajorVersion) { onRequiredJavaMajorChange(installPlan?.javaMajorVersion) }
    LaunchedEffect(selectedVersion?.id) {
        val current = selectedVersion
        installPlan = null
        launchArguments = null
        installMessage = null
        installError = null
        verificationMessage = null
        planError = null
        if (current != null) {
            planLoading = true
            try {
                installPlan = createMinecraftInstallPlan(current, launcherPlatform.targetOs, launcherPlatform.architecture, includeNativeLibraries = !launcherPlatform.isAndroid)
                launchArguments = fetchMinecraftLaunchArguments(current, launcherPlatform)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                planError = error.message?.take(180) ?: "Unknown metadata error."
            } finally {
                planLoading = false
            }
        }
    }

    Column(modifier.background(Panel, RoundedCornerShape(18.dp))
        .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(22.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("MINECRAFT", color = Gold, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
            Text("Java Edition", color = White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Choose an official game version.", color = Muted, fontSize = 13.sp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("GAME VERSION", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            Box {
                Row(Modifier.fillMaxWidth().background(PanelAlt, RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0xFF3A3327), RoundedCornerShape(10.dp))
                    .clickable(enabled = versions.isNotEmpty()) { expanded = true }.padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(selectedVersion?.id ?: if (loading) "Loading versions..." else "Select a version",
                            color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(selectedVersion?.type?.uppercase() ?: "OFFICIAL MOJANG MANIFEST",
                            color = Muted, fontSize = 9.sp)
                    }
                    Text("⌄", color = Gold, fontSize = 20.sp)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                    modifier = Modifier.heightIn(max = 360.dp).background(PanelAlt)) {
                    LazyColumn(Modifier.width(300.dp).heightIn(max = 340.dp)) {
                        items(versions, key = { it.id }) { version ->
                            DropdownMenuItem(text = {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(version.id, color = White)
                                    Text(version.type, color = Muted, fontSize = 10.sp)
                                }
                            }, onClick = { selectedVersion = version; expanded = false })
                        }
                    }
                }
            }
            if (errorMessage != null) {
                Text(errorMessage!!, color = Color(0xFFE09A83), fontSize = 10.sp)
                Text("RETRY", color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { refreshVersions() }.padding(vertical = 4.dp))
            } else {
                Text(if (loading) "Connecting to Mojang..." else "${versions.size} versions received from Mojang",
                    color = Muted, fontSize = 10.sp)
            }
            if (detailsLoading) {
                Text("Loading version metadata...", color = Muted, fontSize = 10.sp)
            } else if (detailsError) {
                Text("Version metadata unavailable. Select again to retry.", color = Color(0xFFE09A83), fontSize = 10.sp)
            } else {
                versionDetails?.let { details ->
                    Column(
                        Modifier.fillMaxWidth().background(PanelAlt, RoundedCornerShape(10.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text("VERSION DETAILS", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text("Java required: ${details.javaMajorVersion?.toString() ?: "Not specified"}",
                            color = White, fontSize = 10.sp)
                        Text("Libraries: ${details.libraryCount}", color = White, fontSize = 10.sp)
                        Text("Assets index: ${details.assetIndexId ?: "Not specified"}",
                            color = Muted, fontSize = 9.sp)
                        Text("Client file: ${if (details.clientDownloadUrl != null) "Available" else "Not listed"}",
                            color = Muted, fontSize = 9.sp)
                    }
                }
            }
            if (planLoading) {
                Text("Preparing download manifest...", color = Muted, fontSize = 10.sp)
            } else if (planError != null) {
                Text("Manifest error: ${planError}", color = Color(0xFFE09A83), fontSize = 10.sp)
            } else {
                installPlan?.let { plan ->
                    Text(
                        "${launcherPlatform.displayName} plan: ${plan.plannedFileCount} files • ${plan.libraries.size} libraries • ${plan.nativeLibraries.size} native • ${"%.1f".format(plan.totalKnownBytes / 1_000_000_000.0)} GB known",
                        color = Gold,
                        fontSize = 10.sp
                    )
                }
                launchArguments?.let { args ->
                    Text("Launch metadata: ${args.jvmArguments.size} JVM args • ${args.gameArguments.size} game args • ${if (args.usesModernArgumentFormat) "Modern" else "Legacy"} format", color = Muted, fontSize = 9.sp)
                }
            }
            if (installing) {
                val progress = installProgress
                Text(
                    progress?.let { "Downloading ${it.currentFile} • ${(it.fraction * 100).toInt()}%" }
                        ?: "Starting installation...",
                    color = Gold, fontSize = 10.sp
                )
                LinearProgressIndicator(
                    progress = { progress?.fraction ?: 0f },
                    modifier = Modifier.fillMaxWidth(),
                    color = Gold,
                    trackColor = PanelAlt
                )
            }
            installMessage?.let { Text(it, color = Gold, fontSize = 10.sp) }
            installError?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
            verificationMessage?.let { Text(it, color = Gold, fontSize = 10.sp) }
            verificationError?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
            Box(
                Modifier.fillMaxWidth()
                    .background(if (verificationRunning || installPlan == null || installMessage == null) PanelAlt else Color(0xFF282116), RoundedCornerShape(9.dp))
                    .border(1.dp, Color(0xFF55452A), RoundedCornerShape(9.dp))
                    .clickable(enabled = !verificationRunning && installPlan != null && installMessage != null) {
                        val plan = installPlan ?: return@clickable
                        verificationRunning = true
                        verificationMessage = null
                        verificationError = null
                        scope.launch {
                            try {
                                val missing = verifyMinecraftInstallation(plan, defaultMinecraftDirectory())
                                verificationMessage = if (missing.isEmpty()) "Verification passed: all planned files match their metadata."
                                    else "Verification found ${missing.size} missing or invalid files."
                            } catch (error: Exception) {
                                verificationError = error.message ?: "Installation verification failed."
                            } finally {
                                verificationRunning = false
                            }
                        }
                    }.padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (verificationRunning) "VERIFYING FILES..." else "VERIFY INSTALLATION",
                    color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier.fillMaxWidth()
                    .background(if (installing || installPlan == null) Color(0xFF55452A) else Gold, RoundedCornerShape(10.dp))
                    .clickable(enabled = !installing && installPlan != null) {
                        val plan = installPlan ?: return@clickable
                        installing = true
                        installProgress = null
                        installError = null
                        installMessage = null
                        scope.launch {
                            try {
                                val installedAt = downloadMinecraftInstallPlan(
                                    plan = plan,
                                    gameDirectory = defaultMinecraftDirectory()
                                ) { progress -> scope.launch { installProgress = progress } }
                                installMessage = "Minecraft ${plan.versionId} files installed at $installedAt"
                            } catch (error: Exception) {
                                installError = error.message ?: "Installation failed. Check storage and internet."
                            } finally {
                                installing = false
                            }
                        }
                    }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when {
                        installing -> "INSTALLING..."
                        installPlan == null -> "PREPARING INSTALL..."
                        installMessage != null -> "INSTALL AGAIN"
                        else -> "INSTALL MINECRAFT"
                    },
                    color = if (installPlan == null || installing) Color(0xFFD7C6A5) else Background,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }
            val javaCompatible = isJavaRuntimeCompatible(javaRuntime, installPlan?.javaMajorVersion)
            Text(
                "Java: ${javaRuntime.version ?: javaRuntime.detail} • Required: ${installPlan?.javaMajorVersion ?: "version metadata pending"} • ${if (javaCompatible) "Compatible" else "Not ready"}",
                color = if (javaCompatible) Gold else Muted,
                fontSize = 10.sp
            )
            launchMessage?.let { Text(it, color = Gold, fontSize = 10.sp) }
            launchError?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
            val launchReady = !launcherPlatform.isAndroid && accountSession != null && javaCompatible && installPlan != null && launchArguments != null && installMessage != null && !launchBusy
            Box(
                Modifier.fillMaxWidth().background(if (launchReady) Gold else PanelAlt, RoundedCornerShape(10.dp))
                    .border(1.dp, if (launchReady) Gold else Color(0xFF55452A), RoundedCornerShape(10.dp))
                    .clickable(enabled = launchReady) {
                        val plan = installPlan ?: return@clickable
                        val metadata = launchArguments ?: return@clickable
                        val account = accountSession ?: return@clickable
                        launchBusy = true
                        launchMessage = null
                        launchError = null
                        scope.launch {
                            try {
                                val invalidFiles = verifyMinecraftInstallation(plan, defaultMinecraftDirectory())
                                check(invalidFiles.isEmpty()) {
                                    "Installation check failed: ${invalidFiles.size} required files are missing or invalid. Install Minecraft again."
                                }
                                val result = launchInstalledMinecraft(
                                    runtime = detectJavaRuntime(), requiredJavaMajor = plan.javaMajorVersion,
                                    metadata = metadata, plan = plan,
                                    options = MinecraftLaunchOptions(minimumMemoryMb, maximumMemoryMb, defaultMinecraftDirectory()),
                                    account = account
                                )
                                if (result.started) launchMessage = result.message else launchError = result.message
                            } catch (e: Exception) { launchError = e.message ?: "Minecraft launch failed." }
                            finally { launchBusy = false }
                        }
                    }.padding(vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(when {
                    launcherPlatform.isAndroid -> "ANDROID JAVA LAUNCH NOT AVAILABLE"
                    launchBusy -> "STARTING MINECRAFT…"
                    accountSession == null -> "SIGN IN TO PLAY"
                    !javaCompatible -> "JAVA RUNTIME NOT READY"
                    installMessage == null -> "INSTALL MINECRAFT FIRST"
                    else -> "PLAY ${selectedVersion?.id ?: ""}"
                }, color = if (launchReady) Background else Color(0xFFD7C6A5), fontSize = 11.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 0.7.sp)
            }
            Text(if (accountSession != null) "Authenticated: ${accountSession.username} • Java ownership verified" else "Open Account to sign in with Microsoft. PLAY requires verified Java ownership, installed files and a compatible desktop Java runtime.",
                color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun SettingsPanel(
    modifier: Modifier = Modifier,
    minimumMemoryMb: Float,
    maximumMemoryMb: Float,
    onMinimumMemoryChange: (Float) -> Unit,
    onMaximumMemoryChange: (Float) -> Unit,
    selectedRenderer: String,
    onRendererChange: (String) -> Unit,
    requiredJavaMajor: Int?,
    onRuntimeInstalled: () -> Unit
) {
    Column(modifier.background(Panel, RoundedCornerShape(18.dp))
        .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("QUICK SETTINGS", color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        SettingValue("Loader", "Vanilla")
        val runtimeScope = rememberCoroutineScope()
        var runtimeInstalling by remember { mutableStateOf(false) }
        var runtimeMessage by remember { mutableStateOf<String?>(null) }
        val detectedRuntime = detectJavaRuntime()
        SettingValue("Java runtime", detectedRuntime.version ?: "Not validated")
        Text("Minecraft requires Java ${requiredJavaMajor ?: "version not detected"}", color = Muted, fontSize = 9.sp)
        if (detectLauncherPlatform().isAndroid) {
            Text("Use the Runtime Manager section to install Java 17, 21 or 25 and run the on-device startup validation.",
                color = Muted, fontSize = 9.sp)
            Text(if (detectedRuntime.available) "Android JVM startup validation: PASSED" else "Android JVM startup validation: NOT PASSED",
                color = if (detectedRuntime.available) Gold else Color(0xFFE0B56C), fontSize = 9.sp)
        } else {
            val javaToInstall = requiredJavaMajor ?: 21
            Button(enabled = !runtimeInstalling, onClick = {
                runtimeInstalling = true
                runtimeMessage = "Resolving Temurin Java $javaToInstall…"
                runtimeScope.launch {
                    try {
                        val installed = installManagedJavaRuntime(javaToInstall)
                        runtimeMessage = "Installed ${installed.version} • ${installed.executable}"
                        onRuntimeInstalled()
                    } catch (e: Exception) {
                        runtimeMessage = e.message ?: "Java runtime installation failed."
                    } finally { runtimeInstalling = false }
                }
            }) { Text(if (runtimeInstalling) "INSTALLING JAVA $javaToInstall…" else "INSTALL JAVA $javaToInstall") }
            runtimeMessage?.let { Text(it, color = Muted, fontSize = 9.sp) }
        }
        Text("MEMORY ALLOCATION", color = Gold, fontSize = 10.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
        Text("Minimum: ${minimumMemoryMb.toInt()} MB", color = White, fontSize = 10.sp)
        Slider(value = minimumMemoryMb, onValueChange = { onMinimumMemoryChange(it.coerceAtMost(maximumMemoryMb)) },
            valueRange = 512f..8192f, steps = 14)
        Text("Maximum: ${maximumMemoryMb.toInt()} MB", color = White, fontSize = 10.sp)
        Slider(value = maximumMemoryMb, onValueChange = { onMaximumMemoryChange(it.coerceAtLeast(minimumMemoryMb)) },
            valueRange = 1024f..16384f, steps = 29)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF302C26)))
        Text("GRAPHICS RENDERER", color = Gold, fontSize = 10.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
        Text("Choose a rendering backend", color = Muted, fontSize = 9.sp)
        RendererOption("Auto", "Recommended default", selectedRenderer == "Auto") { onRendererChange("Auto") }
        RendererOption("Holy GL4ES", "Unavailable until Android native package is installed", selectedRenderer == "Holy GL4ES", enabled = false) { onRendererChange("Holy GL4ES") }
        RendererOption("LTW", "Unavailable until Android native package is installed", selectedRenderer == "LTW", enabled = false) { onRendererChange("LTW") }
        RendererOption("Freedreno", "Unavailable until Android native package is installed", selectedRenderer == "Freedreno", enabled = false) { onRendererChange("Freedreno") }
        RendererOption("Zink", "Unavailable until Android native package is installed", selectedRenderer == "Zink", enabled = false) { onRendererChange("Zink") }
        RendererOption("Turnip", "Unavailable until Android native package is installed", selectedRenderer == "Turnip", enabled = false) { onRendererChange("Turnip") }
        DeviceDiagnosticsPanel()
        Spacer(Modifier.weight(1f))
        Text("Only Auto is selectable until a renderer binary is packaged, license-checked and loaded successfully. No third-party renderer is currently integrated.",
            color = Muted, fontSize = 9.sp)
    }
}

@Composable
private fun RendererOption(name: String, detail: String, selected: Boolean, enabled: Boolean = true, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(if (selected) Color(0xFF282116) else PanelAlt, RoundedCornerShape(8.dp))
        .border(1.dp, if (selected) Gold else Color(0xFF302C26), RoundedCornerShape(8.dp))
        .clickable(enabled = enabled, onClick = onSelect).padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, color = if (!enabled) Muted else if (selected) Gold else White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Muted, fontSize = 8.sp)
        }
        Text(if (selected) "●" else "○", color = if (selected) Gold else Muted, fontSize = 12.sp)
    }
}

@Composable
private fun SettingValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label.uppercase(), color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
        Text(value, color = White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Footer() {
    Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text("MINECRAFT JAVA EDITION", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
        Text("Independent launcher • Not affiliated with Mojang or Microsoft", color = Muted, fontSize = 9.sp)
    }
}


@Composable
private fun DeviceDiagnosticsPanel() {
    val info = remember { readLauncherDeviceDiagnostics() }
    Column(
        Modifier.fillMaxWidth().background(PanelAlt, RoundedCornerShape(9.dp))
            .border(1.dp, Color(0xFF3A3327), RoundedCornerShape(9.dp)).padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("DEVICE COMPATIBILITY", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(info.device, color = White, fontSize = 9.sp, maxLines = 1)
        Text("${info.operatingSystem} • ${info.primaryArchitecture}${info.apiLevel?.let { " • API $it" } ?: ""}",
            color = Muted, fontSize = 8.sp)
        Text("ABIs: ${info.supportedAbis.joinToString().ifBlank { "Unknown" }}",
            color = Muted, fontSize = 8.sp, maxLines = 2)
        Text("RAM: ${info.availableMemoryMb} MB available / ${info.totalMemoryMb} MB total",
            color = Muted, fontSize = 8.sp)
        Text("Free storage: ${info.freeStorageMb} MB", color = Muted, fontSize = 8.sp)
        Text("Game files: ${info.appDataDirectory}", color = Muted, fontSize = 7.sp, maxLines = 1)
        Text(if (info.javaLaunchSupported) "Java launch: desktop process supported" else "Java launch: Android runtime integration pending",
            color = if (info.javaLaunchSupported) Gold else Color(0xFFE0B56C), fontSize = 8.sp)
        Text("GPU: ${info.gpuRenderer}", color = White, fontSize = 8.sp, maxLines = 1)
        Text("OpenGL: ${info.openGlVersion}", color = Muted, fontSize = 8.sp, maxLines = 1)
        Text("Vulkan hardware: ${if (info.vulkanAvailable) "Detected" else "Not detected"}", color = Muted, fontSize = 8.sp)
        val preflight = evaluateAndroidLaunchPreflight(info, null, 0L)
        Text(if (preflight.ready) "Android preflight: READY" else "Android preflight: BLOCKED",
            color = if (preflight.ready) Gold else Color(0xFFE0B56C), fontSize = 8.sp)
        preflight.blockers.forEach { Text("• $it", color = Color(0xFFE09A83), fontSize = 7.sp, maxLines = 2) }
        preflight.warnings.forEach { Text("• $it", color = Muted, fontSize = 7.sp, maxLines = 2) }
        assessAndroidGraphicsBackends(info).forEach { backend ->
            Text("${backend.backend.name}: ${if (backend.integrated) "Integrated" else "Not integrated"} — ${backend.detail}",
                color = if (backend.selectable) Gold else Muted, fontSize = 7.sp, maxLines = 2)
        }
        Text(info.graphicsStatus, color = Muted, fontSize = 7.sp, maxLines = 2)
    }
}
