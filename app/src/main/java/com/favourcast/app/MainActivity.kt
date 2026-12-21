package com.favourcast.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : ComponentActivity() {
    private val captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val service = Intent(this, MirrorService::class.java).apply {
                action = MirrorService.ACTION_START
                putExtra(MirrorService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(MirrorService.EXTRA_RESULT_DATA, result.data)
            }
            startForegroundService(service)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FavourCastScreen(
                tvUrl = "http://${localIpv4()}:8080/tv",
                onStart = {
                    val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    captureLauncher.launch(manager.createScreenCaptureIntent())
                },
                onStop = { startService(Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_STOP)) }
            )
        }
    }

    private fun localIpv4(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress ?: "PHONE-IP"
        } catch (_: Exception) { "PHONE-IP" }
    }
}

@Composable
private fun FavourCastScreen(tvUrl: String, onStart: () -> Unit, onStop: () -> Unit) {
    var mirroring by remember { mutableStateOf(false) }
    val bg = Color(0xFF080B16)
    val card = Color(0xFF151B2D)
    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8B7CFF), secondary = Color(0xFF39D7E8), background = bg)) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF17133A), bg, Color(0xFF080B16))))
                .verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFF302A66), modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Cast, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("FAVOUR CAST", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp)
                    Text("Your screen, on the big screen", color = Color(0xFFB7B9D0), fontSize = 12.sp)
                }
                Spacer(Modifier.weight(1f))
                Surface(color = Color(0xFF203A3B), shape = RoundedCornerShape(30.dp)) {
                    Text("BETA", color = Color(0xFF67E8D5), modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            Surface(color = card.copy(alpha = .94f), shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("SCREEN MIRRORING", color = Color(0xFF9EA8D0), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (mirroring) "You're sharing" else "Ready to connect?", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Text(if (mirroring) "Keep this app running while you mirror." else "Mirror your Android screen to your LG TV.", color = Color(0xFFB7B9D0), fontSize = 13.sp)
                        }
                        Icon(Icons.Default.Monitor, null, tint = Color(0xFF8B7CFF), modifier = Modifier.size(46.dp))
                    }
                    Button(
                        onClick = { if (mirroring) { onStop(); mirroring = false } else { onStart(); mirroring = true } },
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (mirroring) Color(0xFF9B344F) else Color(0xFF7060E8)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(if (mirroring) Icons.Default.Stop else Icons.Default.Cast, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (mirroring) "Stop mirroring" else "Start screen mirroring", fontWeight = FontWeight.Bold)
                    }
                    Text("Android will ask you to approve screen capture before sharing begins.", color = Color(0xFF929BB8), fontSize = 11.sp)
                }
            }

            Surface(color = card, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CONNECT YOUR LG TV", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("1. Connect your phone and TV to the same Wi-Fi.", color = Color(0xFFB7B9D0), fontSize = 13.sp)
                    Text("2. Open the web browser on your LG TV.", color = Color(0xFFB7B9D0), fontSize = 13.sp)
                    Text("3. Enter this address:", color = Color(0xFFB7B9D0), fontSize = 13.sp)
                    Surface(color = Color(0xFF0B1020), shape = RoundedCornerShape(12.dp)) {
                        Text(tvUrl, color = Color(0xFF63D9E8), modifier = Modifier.fillMaxWidth().padding(13.dp), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    Text("Start mirroring first, then open the address on your TV.", color = Color(0xFF929BB8), fontSize = 11.sp)
                }
            }

            Surface(color = card, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("COMING NEXT", color = Color.White, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Cast, null, tint = Color(0xFF8B7CFF)); Spacer(Modifier.width(9.dp)); Text("Photo, video and music casting", color = Color(0xFFB7B9D0), fontSize = 13.sp) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Monitor, null, tint = Color(0xFF8B7CFF)); Spacer(Modifier.width(9.dp)); Text("TV discovery and connection history", color = Color(0xFFB7B9D0), fontSize = 13.sp) }
                }
            }
            Text("Favour Cast • Local Wi-Fi only • Your permission, every session", color = Color(0xFF707995), fontSize = 10.sp)
        }
    }
}
