package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun ModrinthLibraryScreen(type: ModrinthContentType) {
    var query by remember(type) { mutableStateOf("") }
    var gameVersion by remember(type) { mutableStateOf("1.21.1") }
    var loader by remember(type) { mutableStateOf("fabric") }
    var projects by remember(type) { mutableStateOf<List<ModrinthProject>>(emptyList()) }
    var selectedProject by remember { mutableStateOf<ModrinthProject?>(null) }
    var versions by remember { mutableStateOf<List<ModrinthVersion>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Search Modrinth to browse community content.") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope= rememberCoroutineScope()

    Column(Modifier.fillMaxSize().background(Color(0xFF141414),RoundedCornerShape(18.dp)).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(
            when(type) {
                ModrinthContentType.MOD -> "MODS"
                ModrinthContentType.MODPACK -> "MODPACKS"
                ModrinthContentType.RESOURCE_PACK -> "RESOURCE PACKS"
            },
            color=Color(0xFFD5A84F),fontSize=19.sp,fontWeight=FontWeight.Black
        )
        Text("Powered by Modrinth • Minecraft Java Edition",color=Color(0xFF96918A),fontSize=11.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.weight(1f),
                label={Text("Search Modrinth")},singleLine=true)
            Button(enabled=!loading,onClick={
                scope.launch {
                    loading=true; error=null; selectedProject=null; versions=emptyList()
                    try {
                        projects=searchModrinthProjects(query,type,gameVersion,if(type==ModrinthContentType.MOD) loader else null)
                        status="Found ${projects.size} projects."
                    } catch(e:Exception) { error=e.message ?: "Modrinth search failed." }
                    finally { loading=false }
                }
            }) { Text(if(loading) "..." else "SEARCH") }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value=gameVersion,onValueChange={gameVersion=it},modifier=Modifier.weight(1f),
                label={Text("Minecraft version")},singleLine=true)
            if(type==ModrinthContentType.MOD) {
                OutlinedTextField(value=loader,onValueChange={loader=it.lowercase()},modifier=Modifier.weight(1f),
                    label={Text("Loader: fabric / forge / neoforge")},singleLine=true)
            }
        }
        Text(status,color=Color(0xFF96918A),fontSize=10.sp)
        error?.let { Text(it,color=Color(0xFFE09A83),fontSize=11.sp) }
        selectedProject?.let { project ->
            Text("VERSIONS • ${project.title}",color=Color(0xFFD5A84F),fontWeight=FontWeight.Bold)
            LazyColumn(Modifier.heightIn(max=190.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                items(versions,key={it.id}) { version ->
                    Row(Modifier.fillMaxWidth().background(Color(0xFF1B1A18),RoundedCornerShape(8.dp)).padding(9.dp),
                        horizontalArrangement=Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${version.name} • ${version.versionNumber}",color=Color(0xFFF4F1EA),fontSize=11.sp)
                            Text(version.loaders.joinToString()+ " • "+version.gameVersions.joinToString(),color=Color(0xFF96918A),fontSize=9.sp)
                        }
                        val file=version.files.firstOrNull { it.primary } ?: version.files.firstOrNull()
                        Button(enabled=file!=null,onClick={
                            if(file!=null) scope.launch {
                                loading=true; error=null
                                try {
                                    if(type==ModrinthContentType.MODPACK) {
                                        val archive=downloadModrinthModpack(file,defaultMinecraftDirectory())
                                        val baseId=(project.slug.ifBlank { project.id }).replace(Regex("[^A-Za-z0-9._-]"), "_")
                                        val versionId=version.versionNumber.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                        val profileId="${baseId.take(36)}-${versionId.take(24)}"
                                        val imported=importModrinthModpack(
                                            archivePath=archive,
                                            profileId=profileId,
                                            profilesRoot="${defaultMinecraftDirectory()}/profiles",
                                            onProgress={ status=it }
                                        )
                                        status="Imported ${imported.name} • Minecraft ${imported.gameVersion} • ${imported.installedFiles} files • Profile: ${imported.directory}"
                                    } else {
                                        val path=installModrinthFile(file,type,defaultMinecraftDirectory())
                                        status="Installed: $path"
                                    }
                                } catch(e:Exception) { error=e.message ?: "Download/install failed." }
                                finally { loading=false }
                            }
                        }) { Text("INSTALL") }
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)) {
            items(projects,key={it.id}) { project ->
                Column(Modifier.fillMaxWidth().background(Color(0xFF1B1A18),RoundedCornerShape(9.dp))
                    .clickable(enabled=!loading) {
                        selectedProject=project
                        scope.launch {
                            loading=true; error=null
                            try {
                                versions=fetchModrinthProjectVersions(project.id,gameVersion,
                                    if(type==ModrinthContentType.MOD) loader else null)
                                status="${versions.size} versions available for ${project.title}."
                            } catch(e:Exception) { error=e.message ?: "Could not load project versions." }
                            finally { loading=false }
                        }
                    }.padding(11.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(project.title,color=Color(0xFFF4F1EA),fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                    Text(project.description,color=Color(0xFF96918A),fontSize=10.sp,maxLines=2)
                    Text("${project.downloads} downloads",color=Color(0xFFD5A84F),fontSize=9.sp)
                }
            }
        }
        if(type==ModrinthContentType.MODPACK) {
            Text("Install creates an isolated profile folder, verifies indexed files, applies overrides, and registers it in Profiles. Profile launching is not yet enabled.",
                color=Color(0xFF96918A),fontSize=9.sp)
        }
    }
}
