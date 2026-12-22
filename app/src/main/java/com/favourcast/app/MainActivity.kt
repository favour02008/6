package com.favourcast.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : ComponentActivity() {
    private var pendingTv: TvDevice? = null
    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchScreenCapture() else Toast.makeText(this, "Audio permission declined. Screen video can still be shared.", Toast.LENGTH_LONG).show()
    }
    private fun launchScreenCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }
    private val captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val service = Intent(this, MirrorService::class.java).apply {
                action = MirrorService.ACTION_START
                putExtra(MirrorService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(MirrorService.EXTRA_RESULT_DATA, result.data)
            }
            startForegroundService(service)
            pendingTv?.let { tv ->
                lifecycleScope.launch {
                    delay(1_200)
                    val launched = withContext(Dispatchers.IO) {
                        LgWebOsRemote.openBrowser(tv.address, "http://${localIpv4()}:8080/tv")
                    }
                    Toast.makeText(this@MainActivity, if (launched) "Connecting to ${tv.name}. Approve the connection on your TV if asked." else "Screen sharing started. Your TV may need to accept Favour Cast or open its browser manually.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FavourCastScreen(
                tvUrl = "http://${localIpv4()}:8080/tv",
                onStart = { tv ->
                    pendingTv = tv
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) launchScreenCapture() else audioPermission.launch(Manifest.permission.RECORD_AUDIO)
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
private fun FavourCastScreen(tvUrl: String, onStart: (TvDevice) -> Unit, onStop: () -> Unit) {
    var mirroring by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    val discoveredTvs = remember { mutableStateListOf<TvDevice>() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val bg = Color(0xFF080B16)
    val card = Color(0xFF151B2D)

    suspend fun scanForTvs() {
        scanning = true
        val results = withContext(Dispatchers.IO) { TvDiscovery.scan(context) }
        discoveredTvs.clear()
        discoveredTvs.addAll(results)
        scanning = false
    }

    LaunchedEffect(Unit) {
        scanForTvs()
    }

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
                            Text(if (mirroring) "Keep this app running while you mirror." else "Find your TV and mirror your Android screen.", color = Color(0xFFB7B9D0), fontSize = 13.sp)
                        }
                        Icon(Icons.Default.Monitor, null, tint = Color(0xFF8B7CFF), modifier = Modifier.size(46.dp))
                    }
                    Button(
                        onClick = { if (mirroring) { onStop(); mirroring = false } else { discoveredTvs.firstOrNull()?.let { onStart(it); mirroring = true } } },
                        enabled = mirroring || discoveredTvs.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = if (mirroring) Color(0xFF9B344F) else Color(0xFF7060E8)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(if (mirroring) Icons.Default.Stop else Icons.Default.Cast, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (mirroring) "Stop mirroring" else "Start screen mirroring", fontWeight = FontWeight.Bold)
                    }
                    Text("Approve Android screen capture to begin. This version streams screen video only; system audio is not included yet.", color = Color(0xFF929BB8), fontSize = 11.sp)
                }
            }

            Surface(color = card, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("TVs ON YOUR WI-FI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                if (scanning) "Searching your local network…" else "${discoveredTvs.size} compatible device(s) found",
                                color = Color(0xFF9EA8D0), fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { scope.launch { scanForTvs() } }, enabled = !scanning) {
                            if (scanning) CircularProgressIndicator(modifier = Modifier.size(21.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Refresh, contentDescription = "Scan again", tint = Color(0xFF63D9E8))
                        }
                    }

                    if (discoveredTvs.isEmpty() && !scanning) {
                        Text("No compatible TVs found yet. Make sure your TV is switched on and connected to the same Wi-Fi, then scan again.", color = Color(0xFFB7B9D0), fontSize = 13.sp)
                    }
                    discoveredTvs.forEach { tv ->
                        Surface(color = Color(0xFF0B1020), shape = RoundedCornerShape(15.dp)) {
                            Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Monitor, null, tint = Color(0xFF63D9E8), modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(tv.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        listOf(tv.manufacturer, tv.model).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { tv.address },
                                        color = Color(0xFF9EA8D0), fontSize = 11.sp
                                    )
                                }
                                TextButton(onClick = { onStart(tv); mirroring = true }) {
                                    Text("CONNECT", color = Color(0xFF67E8D5), fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    Text("Favour Cast will try to open the receiver on supported LG webOS TVs. The TV may ask you to approve the connection. Discovery alone does not guarantee every TV supports remote browser launch.", color = Color(0xFF929BB8), fontSize = 10.sp)
                }
            }

            Surface(color = card, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SCREEN MIRRORING ADDRESS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Fallback address: if your TV does not allow remote browser launch, you can still open this address manually after starting mirroring:", color = Color(0xFFB7B9D0), fontSize = 12.sp)
                    Surface(color = Color(0xFF0B1020), shape = RoundedCornerShape(12.dp)) {
                        Text(tvUrl, color = Color(0xFF63D9E8), modifier = Modifier.fillMaxWidth().padding(13.dp), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }

            Text("Favour Cast • Local Wi-Fi only • Your permission, every session", color = Color(0xFF707995), fontSize = 10.sp)
        }
    }
}
