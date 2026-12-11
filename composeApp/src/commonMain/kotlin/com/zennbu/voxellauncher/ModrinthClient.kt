package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*

enum class ModrinthContentType(val apiType: String) {
    MOD("mod"), MODPACK("modpack"), RESOURCE_PACK("resourcepack")
}
data class ModrinthProject(val id:String,val slug:String,val title:String,val description:String,val projectType:String,val downloads:Long,val iconUrl:String?)
data class ModrinthFile(val filename:String,val downloadUrl:String,val primary:Boolean,val size:Long?,val sha1:String?,val sha512:String?)
data class ModrinthVersion(val id:String,val name:String,val versionNumber:String,val gameVersions:List<String>,val loaders:List<String>,val files:List<ModrinthFile>)

private val modrinthJson = Json { ignoreUnknownKeys = true }
private const val MODRINTH_API = "https://api.modrinth.com/v2"

suspend fun searchModrinthProjects(query:String,type:ModrinthContentType,gameVersion:String?=null,loader:String?=null,limit:Int=20):List<ModrinthProject> {
    val facets = buildList {
        add("[\"project_type:${type.apiType}\"]")
        if (!gameVersion.isNullOrBlank()) add("[\"versions:$gameVersion\"]")
        if (type == ModrinthContentType.MOD && !loader.isNullOrBlank()) add("[\"categories:$loader\"]")
    }.joinToString(prefix="[",postfix="]",separator=",")
    val url = "$MODRINTH_API/search?query=${query.trim().replace(" ","%20")}&facets=$facets&limit=${limit.coerceIn(1,100)}"
    val http=HttpClient(CIO)
    return try {
        val root=modrinthJson.parseToJsonElement(http.get(url).bodyAsText()).jsonObject
        root["hits"]?.jsonArray.orEmpty().mapNotNull { item ->
            val obj=item.jsonObject
            ModrinthProject(
                id=obj["project_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                slug=obj["slug"]?.jsonPrimitive?.contentOrNull ?: "",
                title=obj["title"]?.jsonPrimitive?.contentOrNull ?: "Untitled",
                description=obj["description"]?.jsonPrimitive?.contentOrNull ?: "",
                projectType=obj["project_type"]?.jsonPrimitive?.contentOrNull ?: type.apiType,
                downloads=obj["downloads"]?.jsonPrimitive?.longOrNull ?: 0L,
                iconUrl=obj["icon_url"]?.jsonPrimitive?.contentOrNull
            )
        }
    } finally { http.close() }
}

suspend fun fetchModrinthProjectVersions(projectId:String,gameVersion:String?=null,loader:String?=null):List<ModrinthVersion> {
    require(projectId.isNotBlank())
    val filters=buildList {
        if (!gameVersion.isNullOrBlank()) add("game_versions=%5B%22$gameVersion%22%5D")
        if (!loader.isNullOrBlank()) add("loaders=%5B%22$loader%22%5D")
    }.joinToString("&")
    val url="$MODRINTH_API/project/$projectId/version"+if(filters.isBlank()) "" else "?$filters"
    val http=HttpClient(CIO)
    return try {
        modrinthJson.parseToJsonElement(http.get(url).bodyAsText()).jsonArray.map { item ->
            val obj=item.jsonObject
            val files=obj["files"]?.jsonArray.orEmpty().mapNotNull { entry ->
                val f=entry.jsonObject
                val hashes=f["hashes"]?.jsonObject
                val download=f["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                ModrinthFile(
                    filename=f["filename"]?.jsonPrimitive?.contentOrNull ?: "download",
                    downloadUrl=download,
                    primary=f["primary"]?.jsonPrimitive?.booleanOrNull ?: false,
                    size=f["size"]?.jsonPrimitive?.longOrNull,
                    sha1=hashes?.get("sha1")?.jsonPrimitive?.contentOrNull,
                    sha512=hashes?.get("sha512")?.jsonPrimitive?.contentOrNull
                )
            }
            ModrinthVersion(
                id=obj["id"]?.jsonPrimitive?.contentOrNull ?: "",
                name=obj["name"]?.jsonPrimitive?.contentOrNull ?: "Release",
                versionNumber=obj["version_number"]?.jsonPrimitive?.contentOrNull ?: "",
                gameVersions=obj["game_versions"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                loaders=obj["loaders"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                files=files
            )
        }
    } finally { http.close() }
}

suspend fun installModrinthFile(file:ModrinthFile,type:ModrinthContentType,gameDirectory:String):String {
    require(type!=ModrinthContentType.MODPACK) { "Modpacks need the .mrpack profile installer." }
    require(file.filename.matches(Regex("[A-Za-z0-9._ -]+"))) { "Unsafe Modrinth filename." }
    val folder=if(type==ModrinthContentType.MOD) "mods" else "resourcepacks"
    val destination="$gameDirectory/$folder/${file.filename}"
    platformDownloadFile(file.downloadUrl,destination,file.sha1,file.size) { }
    return destination
}

suspend fun downloadModrinthModpack(file:ModrinthFile,gameDirectory:String):String {
    require(file.filename.endsWith(".mrpack",ignoreCase=true)) { "Selected file is not a Modrinth .mrpack." }
    val safeName=file.filename.replace(Regex("[^A-Za-z0-9._-]"),"_")
    val destination="$gameDirectory/modpacks/$safeName"
    platformDownloadFile(file.downloadUrl,destination,file.sha1,file.size) { }
    return destination
}
