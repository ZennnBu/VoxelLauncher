package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64

private const val VAULT_SERVICE = "VoxelLauncher"

private fun runCredentialCommand(command: List<String>, input: String? = null): String {
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    if (input != null) process.outputStream.bufferedWriter().use { it.write(input) }
    val output = process.inputStream.bufferedReader().readText()
    check(process.waitFor() == 0) { "Operating-system credential vault failed: $output" }
    return output.trim()
}

actual suspend fun platformStoreAccountSecret(accountKey: String, secret: String) = withContext(Dispatchers.IO) {
    require(accountKey.matches(Regex("[A-Za-z0-9._-]{1,100}")) && secret.isNotBlank())
    when {
        System.getProperty("os.name", "").contains("mac", true) -> runCredentialCommand(
            listOf("security", "add-generic-password", "-U", "-a", accountKey, "-s", VAULT_SERVICE, "-w", secret)
        )
        System.getProperty("os.name", "").contains("win", true) -> {
            val script = "$" + "s=[Console]::In.ReadToEnd(); $" + "b=[Convert]::FromBase64String($" + "s); $" +
                "e=[Security.Cryptography.ProtectedData]::Protect($" + "b,$" + "null,[Security.Cryptography.DataProtectionScope]::CurrentUser); " +
                "[IO.Directory]::CreateDirectory((Join-Path $" + "env:USERPROFILE '.voxel-launcher')) | Out-Null; " +
                "[IO.File]::WriteAllBytes((Join-Path $" + "env:USERPROFILE '.voxel-launcher\\account-${accountKey}.dat'),$" + "e)"
            runCredentialCommand(listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", script),
                Base64.getEncoder().encodeToString(secret.toByteArray()))
        }
        else -> runCredentialCommand(
            listOf("secret-tool", "store", "--label=VoxelLauncher account", "service", VAULT_SERVICE, "account", accountKey),
            secret
        )
    }
}

actual suspend fun platformReadAccountSecret(accountKey: String): String? = withContext(Dispatchers.IO) {
    require(accountKey.matches(Regex("[A-Za-z0-9._-]{1,100}")))
    when {
        System.getProperty("os.name", "").contains("mac", true) -> runCredentialCommand(
            listOf("security", "find-generic-password", "-a", accountKey, "-s", VAULT_SERVICE, "-w")
        )
        System.getProperty("os.name", "").contains("win", true) -> {
            val script = "$" + "p=Join-Path $" + "env:USERPROFILE '.voxel-launcher\\account-${accountKey}.dat'; " +
                "if (!(Test-Path $" + "p)) { exit 3 }; $" +
                "e=[IO.File]::ReadAllBytes($" + "p); $" +
                "b=[Security.Cryptography.ProtectedData]::Unprotect($" + "e,$" +
                "null,[Security.Cryptography.DataProtectionScope]::CurrentUser); [Convert]::ToBase64String($" + "b)"
            val encoded = runCatching { runCredentialCommand(listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", script)) }.getOrNull()
                ?: return@withContext null
            String(Base64.getDecoder().decode(encoded))
        }
        else -> runCatching {
            runCredentialCommand(listOf("secret-tool", "lookup", "service", VAULT_SERVICE, "account", accountKey))
        }.getOrNull()
    }
}

actual suspend fun platformDeleteAccountSecret(accountKey: String) = withContext(Dispatchers.IO) {
    require(accountKey.matches(Regex("[A-Za-z0-9._-]{1,100}")))
    when {
        System.getProperty("os.name", "").contains("mac", true) -> runCredentialCommand(
            listOf("security", "delete-generic-password", "-a", accountKey, "-s", VAULT_SERVICE)
        )
        System.getProperty("os.name", "").contains("win", true) -> {
            val script = "$" + "p=Join-Path $" + "env:USERPROFILE '.voxel-launcher\\account-${accountKey}.dat'; " +
                "if (Test-Path $" + "p) { Remove-Item -Force $" + "p }"
            runCredentialCommand(listOf("powershell", "-NoProfile", "-NonInteractive", "-Command", script))
        }
        else -> runCredentialCommand(listOf("secret-tool", "clear", "service", VAULT_SERVICE, "account", accountKey))
    }
}
