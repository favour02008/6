package com.favourcast.app

import android.content.Context
import android.net.wifi.WifiManager
import org.w3c.dom.Element
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import javax.xml.parsers.DocumentBuilderFactory

data class TvDevice(
    val name: String,
    val manufacturer: String,
    val model: String,
    val address: String,
    val descriptionUrl: String
)

/**
 * Finds DLNA/UPnP media-renderer devices on the phone's current local network.
 * This discovers compatible TVs; it does not assume every discovered TV can
 * remotely open a browser page or accept Android screen mirroring.
 */
object TvDiscovery {
    private const val SSDP_ADDRESS = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private const val SCAN_WINDOW_MS = 4_000

    fun scan(context: Context): List<TvDevice> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val multicastLock = wifi.createMulticastLock("favour-cast-ssdp").apply {
            setReferenceCounted(false)
            acquire()
        }

        return try {
            discoverSsdp()
        } finally {
            if (multicastLock.isHeld) multicastLock.release()
        }
    }

    private fun discoverSsdp(): List<TvDevice> {
        val found = linkedMapOf<String, TvDevice>()
        val targets = listOf(
            "urn:schemas-upnp-org:device:MediaRenderer:1",
            "urn:schemas-upnp-org:device:MediaRenderer:2",
            "upnp:rootdevice"
        )

        DatagramSocket().use { socket ->
            socket.soTimeout = 450
            socket.broadcast = true
            val destination = InetAddress.getByName(SSDP_ADDRESS)

            targets.forEach { target ->
                val message = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 2\r\n")
                    append("ST: $target\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                socket.send(DatagramPacket(message, message.size, destination, SSDP_PORT))
            }

            val endAt = System.currentTimeMillis() + SCAN_WINDOW_MS
            val buffer = ByteArray(8_192)
            while (System.currentTimeMillis() < endAt) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val headers = parseHeaders(String(packet.data, 0, packet.length, Charsets.UTF_8))
                    val location = headers["location"] ?: continue
                    val device = readDevice(location, packet.address.hostAddress ?: continue, headers["st"].orEmpty())
                    found[device.address] = device
                } catch (_: SocketTimeoutException) {
                    // Keep listening until the scan window expires.
                } catch (_: Exception) {
                    // Ignore malformed replies and continue discovering other devices.
                }
            }
        }
        return found.values.sortedBy { it.name.lowercase() }
    }

    private fun parseHeaders(response: String): Map<String, String> =
        response.lineSequence().drop(1).mapNotNull { line ->
            val separator = line.indexOf(':')
            if (separator <= 0) null
            else line.substring(0, separator).trim().lowercase() to line.substring(separator + 1).trim()
        }.toMap()

    private fun readDevice(location: String, address: String, serviceType: String): TvDevice {
        return try {
            val connection = URL(location).openConnection().apply {
                connectTimeout = 1_200
                readTimeout = 1_200
            }
            connection.getInputStream().use { input ->
                val factory = DocumentBuilderFactory.newInstance().apply {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                    setFeature("http://xml.org/sax/features/external-general-entities", false)
                    setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                    isXIncludeAware = false
                    isExpandEntityReferences = false
                }
                val document = factory.newDocumentBuilder().parse(input)
                fun value(tag: String) = document.getElementsByTagName(tag)
                    .item(0)?.textContent?.trim().orEmpty()
                val friendlyName = value("friendlyName")
                val manufacturer = value("manufacturer")
                val model = value("modelName")
                TvDevice(
                    name = friendlyName.ifBlank { manufacturer.ifBlank { "Compatible TV" } },
                    manufacturer = manufacturer,
                    model = model,
                    address = address,
                    descriptionUrl = location
                )
            }
        } catch (_: Exception) {
            TvDevice(
                name = if (serviceType.contains("MediaRenderer", true)) "DLNA TV / Media device" else "UPnP device",
                manufacturer = "",
                model = "",
                address = address,
                descriptionUrl = location
            )
        }
    }
}
