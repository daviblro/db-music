package app.musicplayer.cast

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Tiny HTTP server so a Cast receiver can fetch songs that only exist on this phone.
 * Serves `/<token>/song/<id>` (with Range support, for seeking) and `/<token>/art/<id>`.
 * The random token keeps other devices on the network from browsing the library.
 */
class LocalMediaServer(private val context: Context) {
    private val token = UUID.randomUUID().toString().replace("-", "")
    private var socket: ServerSocket? = null

    val port get() = socket?.localPort ?: 0

    fun start() {
        if (socket != null) return
        val s = ServerSocket(0)
        socket = s
        thread(name = "cast-http", isDaemon = true) {
            while (!s.isClosed) {
                val client = runCatching { s.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { handle(client) }; runCatching { client.close() } }
            }
        }
    }

    fun stop() { runCatching { socket?.close() }; socket = null }

    /** Base URL reachable from the Wi-Fi network, or null when not on Wi-Fi / Ethernet. */
    fun baseUrl(): String? {
        val ip = wifiAddress(context) ?: return null
        return "http://$ip:$port/$token"
    }

    private fun handle(client: Socket) {
        client.soTimeout = 15_000
        val input = client.getInputStream()
        val requestLine = readLine(input) ?: return
        val headers = generateSequence { readLine(input)?.takeIf { it.isNotEmpty() } }
            .mapNotNull { line -> line.indexOf(':').takeIf { it > 0 }?.let { line.substring(0, it).trim().lowercase() to line.substring(it + 1).trim() } }
            .toMap()
        val parts = requestLine.split(' ')
        val method = parts.getOrNull(0) ?: return
        val path = parts.getOrNull(1)?.trim('/')?.split('/') ?: return
        val out = client.getOutputStream()
        if (path.size != 3 || path[0] != token) return respond(out, 404, "Not Found")
        val id = path[2].toLongOrNull() ?: return respond(out, 404, "Not Found")
        when (path[1]) {
            "song" -> serveSong(out, id, headers["range"], method == "HEAD")
            "art" -> serveArt(out, id)
            else -> respond(out, 404, "Not Found")
        }
    }

    private fun serveSong(out: OutputStream, id: Long, range: String?, headOnly: Boolean) {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val resolver = context.contentResolver
        val afd = runCatching { resolver.openAssetFileDescriptor(uri, "r") }.getOrNull() ?: return respond(out, 404, "Not Found")
        afd.use {
            val total = it.length.takeIf { l -> l >= 0 } ?: it.parcelFileDescriptor.statSize
            val mime = resolver.getType(uri) ?: "audio/mpeg"
            var start = 0L
            var end = total - 1
            val ranged = range?.startsWith("bytes=") == true
            if (ranged) {
                val (a, b) = range!!.removePrefix("bytes=").split(',').first().split('-').let { p -> p.getOrNull(0).orEmpty() to p.getOrNull(1).orEmpty() }
                if (a.isNotEmpty()) { start = a.toLong(); if (b.isNotEmpty()) end = minOf(b.toLong(), total - 1) }
                else if (b.isNotEmpty()) start = maxOf(0, total - b.toLong())
            }
            val length = end - start + 1
            if (ranged && length <= 0) {
                out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); out.flush(); return
            }
            val head = buildString {
                append(if (ranged) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: $mime\r\nAccept-Ranges: bytes\r\nContent-Length: $length\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n")
                if (ranged) append("Content-Range: bytes $start-$end/$total\r\n")
                append("\r\n")
            }
            out.write(head.toByteArray())
            if (headOnly) return
            it.createInputStream().use { stream ->
                stream.skipFully(start)
                val buf = ByteArray(64 * 1024)
                var left = length
                while (left > 0) {
                    val n = stream.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) break
                    out.write(buf, 0, n); left -= n
                }
            }
            out.flush()
        }
    }

    private fun serveArt(out: OutputStream, id: Long) {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= 29) runCatching { context.contentResolver.loadThumbnail(uri, Size(512, 512), null) }.getOrNull() else null
        bmp ?: return respond(out, 404, "Not Found")
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${bytes.size}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes); out.flush()
    }

    private fun respond(out: OutputStream, code: Int, text: String) {
        out.write("HTTP/1.1 $code $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); out.flush()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun InputStream.skipFully(n: Long) {
        var left = n
        while (left > 0) { val s = skip(left); if (s <= 0) { if (read() < 0) return; left-- } else left -= s }
    }

    companion object {
        fun wifiAddress(context: Context): String? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val net = cm.activeNetwork ?: return null
            val caps = cm.getNetworkCapabilities(net) ?: return null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return null
            return cm.getLinkProperties(net)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
        }

        fun onWifi(context: Context) = wifiAddress(context) != null
    }
}
