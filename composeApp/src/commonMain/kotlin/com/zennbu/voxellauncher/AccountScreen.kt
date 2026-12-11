package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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

private val AccountPanel = Color(0xFF141414)
private val AccountGold = Color(0xFFD5A84F)
private val AccountText = Color(0xFFF4F1EA)
private val AccountMuted = Color(0xFF96918A)

@Composable
fun AccountScreen(
    modifier: Modifier = Modifier,
    clientId: String,
    onClientIdChange: (String) -> Unit,
    account: MinecraftAccountSession?,
    accountStatus: String,
    onAccountChange: (MinecraftAccountSession?) -> Unit
) {
    var deviceCode by remember { mutableStateOf<MicrosoftDeviceCode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier.fillMaxSize().background(AccountPanel, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("MICROSOFT ACCOUNT", color = AccountGold, fontSize = 12.sp,
            letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Text("Official Minecraft Java authentication", color = AccountText,
            fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("VoxelLauncher uses Microsoft's device-code sign-in and verifies Minecraft Java ownership before enabling PLAY.",
            color = AccountMuted, fontSize = 11.sp)
        OutlinedTextField(
            value = clientId,
            onValueChange = onClientIdChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = account == null,
            singleLine = true,
            label = { Text("Microsoft OAuth Application Client ID") },
            placeholder = { Text("Paste your public Client ID") }
        )
        Text("Create a Microsoft Entra app configured for public-client device-code flow. Never add a client secret to this launcher.",
            color = AccountMuted, fontSize = 9.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(enabled = !busy && clientId.isNotBlank() && account == null, onClick = {
                busy = true
                error = null
                message = "Requesting a Microsoft device code…"
                scope.launch {
                    try {
                        deviceCode = requestMicrosoftDeviceCode(clientId.trim())
                        message = "Open the verification page and enter the code below."
                    } catch (e: Exception) {
                        error = e.message ?: "Could not start Microsoft sign-in."
                    } finally { busy = false }
                }
            }) { Text(if (busy && deviceCode == null) "PLEASE WAIT…" else "START SIGN-IN") }

            Button(enabled = !busy && deviceCode != null && account == null, onClick = {
                val code = deviceCode ?: return@Button
                busy = true
                error = null
                message = "Waiting for Microsoft approval…"
                scope.launch {
                    try {
                        val token = pollMicrosoftDeviceCode(clientId.trim(), code) { message = it }
                        val verified = completeMicrosoftSignInAndStore(token, "primary")
                            .copy(clientId = clientId.trim())
                        onAccountChange(verified)
                        deviceCode = null
                        message = "Signed in and Minecraft Java ownership verified."
                    } catch (e: Exception) {
                        error = e.message ?: "Microsoft sign-in failed."
                    } finally { busy = false }
                }
            }) { Text(if (busy && deviceCode != null) "WAITING…" else "I APPROVED") }
        }
        deviceCode?.let { code ->
            Column(Modifier.fillMaxWidth().background(Color(0xFF1B1A18), RoundedCornerShape(10.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("VERIFICATION CODE", color = AccountMuted, fontSize = 9.sp, letterSpacing = 1.sp)
                Text(code.userCode, color = AccountGold, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text(code.verificationUri, color = AccountText, fontSize = 12.sp)
                Text("Code expires in about ${code.expiresInSeconds / 60} minutes. Keep this launcher open while approval is checked.",
                    color = AccountMuted, fontSize = 9.sp)
            }
        }
        if (account != null) {
            Column(Modifier.fillMaxWidth().background(Color(0xFF1B1A18), RoundedCornerShape(10.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("CONNECTED ACCOUNT", color = AccountGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(account.username, color = AccountText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Minecraft Java profile verified • refresh token stored in device credential storage",
                    color = AccountMuted, fontSize = 9.sp)
            }
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        platformDeleteAccountSecret("primary")
                        onAccountChange(null)
                        deviceCode = null
                        message = "Signed out. Saved refresh credentials removed from the OS vault."
                    } catch (e: Exception) {
                        error = e.message ?: "Could not sign out cleanly."
                    } finally { busy = false }
                }
            }) { Text("SIGN OUT") }
        }
        Text(accountStatus, color = AccountMuted, fontSize = 10.sp)
        message?.let { Text(it, color = AccountGold, fontSize = 10.sp) }
        error?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
    }
}
