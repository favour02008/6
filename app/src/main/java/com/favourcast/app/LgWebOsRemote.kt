package com.favourcast.app

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Best-effort LG webOS browser launch. The TV may show a pairing approval prompt. */
object LgWebOsRemote {
    fun openBrowser(address: String, targetUrl: String): Boolean {
        val registered = CountDownLatch(1)
        val sentLaunch = AtomicBoolean(false)
        val client = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder().url("ws://$address:3000").build()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val register = """{"type":"register","payload":{"forcePairing":false,"pairingType":"PROMPT","manifest":{"manifestVersion":1,"appVersion":"1.0","signed":{"created":"2026-01-01"," appId":"com.favourcast.app","vendorId":"com.favourcast","localizedAppNames":{"":"Favour Cast"},"localizedVendorNames":{"":"Favour Cast"},"permissions":["LAUNCH","CONTROL_AUDIO","READ_RUNNING_APPS"]},"permissions":["LAUNCH","CONTROL_AUDIO","READ_RUNNING_APPS"]}}}"""
                webSocket.send(register)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("\"type\":\"registered\"") || text.contains("\"type\": \"registered\"")) {
                    val safeUrl = targetUrl.replace("\\", "\\\\").replace("\"", "\\\"")
                    val launch = """{"type":"request","id":"favour-cast-launch","uri":"ssap://system.launcher/launch","payload":{"id":"com.webos.app.browser","params":{"target":"$safeUrl"}}}"""
                    sentLaunch.set(webSocket.send(launch))
                    registered.countDown()
                }
                if (text.contains("ssap://system.launcher/launch") && text.contains("\"type\":\"response\"")) {
                    registered.countDown()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                registered.countDown()
            }
        }
        val socket = client.newWebSocket(request, listener)
        val completed = registered.await(8, TimeUnit.SECONDS)
        socket.close(1000, "Favour Cast finished")
        client.dispatcher.executorService.shutdown()
        return completed && sentLaunch.get()
    }
}
