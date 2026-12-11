package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF090909)
private val Panel = Color(0xFF141414)
private val PanelAlt = Color(0xFF1B1A18)
private val Gold = Color(0xFFD5A84F)
private val White = Color(0xFFF4F1EA)
private val Muted = Color(0xFF96918A)

@Composable
fun App() {
    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = Background) {
            Row(Modifier.fillMaxSize().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Sidebar()
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Header()
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        GamePanel(Modifier.weight(1f).fillMaxHeight())
                        SettingsPanel(Modifier.width(230.dp).fillMaxHeight())
                    }
                    Footer()
                }
            }
        }
    }
}

@Composable
private fun Sidebar() {
    Column(
        Modifier.width(190.dp).fillMaxHeight()
            .background(Panel, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("VOXEL", color = Gold, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("JAVA LAUNCHER", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                NavItem("Overview", true)
                NavItem("Versions")
                NavItem("Settings")
            }
        }
        Text("JAVA EDITION", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) PanelAlt else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
private fun GamePanel(modifier: Modifier = Modifier) {
    Column(
        modifier.background(Panel, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(22.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("MINECRAFT", color = Gold, fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
            Text("Java Edition", color = White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Select a version and get ready to play.", color = Muted, fontSize = 13.sp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("GAME VERSION", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            Box(Modifier.fillMaxWidth().background(PanelAlt, RoundedCornerShape(10.dp))
                .border(1.dp, Color(0xFF3A3327), RoundedCornerShape(10.dp)).padding(15.dp)) {
                Text("Choose Minecraft version", color = White, fontSize = 13.sp)
            }
            Box(Modifier.fillMaxWidth().background(Gold, RoundedCornerShape(10.dp)).padding(vertical = 15.dp),
                contentAlignment = Alignment.Center) {
                Text("PLAY", color = Color(0xFF17120A), fontSize = 14.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            }
            Text("Interface preview — installation and game launch are not connected yet.", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun SettingsPanel(modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(18.dp))
        .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("QUICK SETTINGS", color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        SettingValue("Loader", "Vanilla")
        SettingValue("Java runtime", "Auto detect")
        SettingValue("Memory", "Auto")
        Spacer(Modifier.weight(1f))
        Text("Only essential launcher settings.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun SettingValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label.uppercase(), color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
        Text(value, color = White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF302C26)))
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
