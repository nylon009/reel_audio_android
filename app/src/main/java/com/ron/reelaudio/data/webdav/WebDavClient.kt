package com.ron.reelaudio.data.webdav

import com.ron.reelaudio.domain.model.NasConfig
import com.ron.reelaudio.domain.model.WebDavEntry
import com.ron.reelaudio.util.LogUtil
import com.ron.reelaudio.util.UrlUtil
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

private const val PROPFIND_BODY =
    "<?xml version=\"1.0\" encoding=\"utf-8\" ?><D:propfind xmlns:D=\"DAV:\"><D:allprop/></D:propfind>"

class WebDavClient(private val config: NasConfig) {
    private val parser = WebDavXmlParser()
    private val baseUrl: String = normalizeBaseUrl(config.url)
    private val basePath: String = try {
        URI(baseUrl).rawPath.orEmpty().trimEnd('/')
    } catch (_: Exception) {
        ""
    }

    fun testConnection(): Boolean = try {
        val response = propfind("/", "0")
        val ok = response.first == 207 || response.first == 200
        if (!ok) LogUtil.w(TAG, "testConnection failed with HTTP ${response.first}")
        ok
    } catch (e: Exception) {
        LogUtil.e(TAG, "testConnection failed", e)
        false
    }

    fun listDirectory(path: String): List<WebDavEntry> {
        val response = propfind(path, "1")
        val code = response.first
        val xml = response.second
        if (code != 207 && code != 200) error("HTTP $code")
        val requestPath = normalizedPath(path)
        return parser.parsePropfindResponse(xml)
            .filter { it.name.isNotBlank() }
            .filter { normalizedPath(pathOf(it.href)) != requestPath }
    }

    fun downloadFile(remotePath: String, localPath: String) {
        val part = File("$localPath.part")
        part.parentFile?.mkdirs()
        part.delete()
        var total = 0L
        var responseCode = 0
        val connection = openConnection(buildUrl(remotePath), "GET", 30000)
        try {
            connection.setRequestProperty("Accept", "*/*")
            responseCode = connection.responseCode
            if (responseCode !in 200..299) error("HTTP $responseCode")
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        total += read
                    }
                }
            }
        } catch (e: Exception) {
            part.delete()
            throw e
        } finally {
            connection.disconnect()
        }
        if (total == 0L) {
            part.delete()
            error("Empty response")
        }
        val target = File(localPath)
        target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        LogUtil.i(TAG, "downloaded $total bytes -> $localPath")
    }

    /**
     * HttpURLConnection rejects non-standard methods on Android, so PROPFIND is sent over a
     * plain socket with a minimal HTTP/1.1 implementation.
     */
    private fun propfind(path: String, depth: String): Response =
        propfindUrl(buildUrl(path), depth, 5)

    private fun propfindUrl(url: String, depth: String, redirectsLeft: Int): Response {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase(Locale.US) ?: error("Missing URL scheme")
        if (scheme != "http" && scheme != "https") error("Unsupported scheme: $scheme")
        val host = uri.host ?: error("Missing URL host")
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val defaultPort = if (scheme == "https") 443 else 80
        val requestTarget = buildString {
            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            uri.rawQuery?.let { append('?').append(it) }
        }
        val hostHeader = if (host.contains(':')) "[$host]" else host

        var socket: Socket? = null
        return try {
            socket = createSocket(scheme, host, port)
            socket.soTimeout = 30000
            val output = socket.getOutputStream()
            val header = buildString {
                append("PROPFIND ").append(requestTarget).append(" HTTP/1.1\r\n")
                append("Host: ").append(hostHeader)
                if (port != defaultPort) append(':').append(port)
                append("\r\n")
                append("User-Agent: ReelAudio/1.0\r\n")
                append("Depth: ").append(depth).append("\r\n")
                append("Content-Type: application/xml; charset=utf-8\r\n")
                append("Content-Length: ").append(PROPFIND_BODY.toByteArray(Charsets.UTF_8).size).append("\r\n")
                authHeader().takeIf { it.isNotEmpty() }?.let {
                    append("Authorization: ").append(it).append("\r\n")
                }
                append("Connection: close\r\n\r\n")
            }
            output.write(header.toByteArray(Charsets.UTF_8))
            output.write(PROPFIND_BODY.toByteArray(Charsets.UTF_8))
            output.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val statusLine = readLine(input) ?: error("Empty HTTP response")
            val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: error("Invalid status line: $statusLine")
            val headers = readHeaders(input)

            if (code in REDIRECT_CODES && redirectsLeft > 0) {
                val location = headers["location"]
                if (!location.isNullOrBlank()) {
                    val next = uri.resolve(location).toString()
                    return propfindUrl(next, depth, redirectsLeft - 1)
                }
            }

            val raw = readBody(input, headers)
            val body = decodeBody(raw, headers["content-encoding"])
            LogUtil.i(TAG, "PROPFIND $requestTarget -> $code")
            Response(code, body)
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun createSocket(scheme: String, host: String, port: Int): Socket {
        val socket: Socket
        if (scheme == "https") {
            val factory = if (config.allowInsecureSSL) {
                insecureSslContext().socketFactory as SSLSocketFactory
            } else {
                SSLSocketFactory.getDefault() as SSLSocketFactory
            }
            val sslSocket = factory.createSocket() as SSLSocket
            sslSocket.connect(InetSocketAddress(host, port), 15000)
            val parameters = sslSocket.sslParameters
            if (!config.allowInsecureSSL) {
                parameters.endpointIdentificationAlgorithm = "HTTPS"
            }
            if (!isIpAddress(host)) {
                try {
                    parameters.serverNames = listOf(SNIHostName(host))
                } catch (_: Exception) {
                }
            }
            sslSocket.sslParameters = parameters
            sslSocket.startHandshake()
            socket = sslSocket
        } else {
            socket = Socket()
            socket.connect(InetSocketAddress(host, port), 15000)
        }
        return socket
    }

    private fun isIpAddress(host: String): Boolean =
        host.contains(':') || IPV4_PATTERN.matches(host)

    private fun readLine(input: InputStream): String? {
        val output = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value == -1) {
                return if (output.size() == 0) null else output.toString("UTF-8")
            }
            if (value == '\n'.code) break
            if (value != '\r'.code) output.write(value)
        }
        return output.toString("UTF-8")
    }

    private fun readHeaders(input: InputStream): Map<String, String> {
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val index = line.indexOf(':')
            if (index <= 0) continue
            val name = line.substring(0, index).trim().lowercase(Locale.US)
            val value = line.substring(index + 1).trim()
            headers[name] = value
        }
        return headers
    }

    private fun readBody(input: InputStream, headers: Map<String, String>): ByteArray {
        val transferEncoding = headers["transfer-encoding"].orEmpty()
        if (transferEncoding.contains("chunked", ignoreCase = true)) {
            return readChunked(input)
        }
        val length = headers["content-length"]?.toLongOrNull()
        if (length != null) {
            if (length <= 0) return ByteArray(0)
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var remaining = length
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
            return output.toByteArray()
        }
        return input.readBytes()
    }

    private fun readChunked(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input) ?: break
            val size = sizeLine.substringBefore(';').trim().toLongOrNull(16) ?: break
            if (size == 0L) {
                while (true) {
                    val trailer = readLine(input) ?: break
                    if (trailer.isEmpty()) break
                }
                break
            }
            var remaining = size
            val buffer = ByteArray(16 * 1024)
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
            readLine(input)
        }
        return output.toByteArray()
    }

    private fun decodeBody(body: ByteArray, contentEncoding: String?): String {
        if (body.isEmpty()) return ""
        if (contentEncoding?.contains("gzip", ignoreCase = true) == true) {
            try {
                return GZIPInputStream(ByteArrayInputStream(body)).use {
                    it.readBytes().toString(Charsets.UTF_8)
                }
            } catch (_: Exception) {
            }
        }
        return body.toString(Charsets.UTF_8)
    }

    private fun openConnection(url: String, method: String, readTimeout: Int): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15000
        connection.readTimeout = readTimeout
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "ReelAudio/1.0")
        authHeader().takeIf { it.isNotEmpty() }?.let {
            connection.setRequestProperty("Authorization", it)
        }
        if (connection is HttpsURLConnection && config.allowInsecureSSL) {
            connection.sslSocketFactory = insecureSslContext().socketFactory
            connection.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        }
        return connection
    }

    private fun authHeader(): String {
        if (config.username.isEmpty() && config.password.isEmpty()) return ""
        val credentials = "${config.username}:${config.password}"
        return "Basic " + Base64.getEncoder().encodeToString(credentials.toByteArray(Charsets.UTF_8))
    }

    private fun buildUrl(path: String): String {
        val normalized = if (path.startsWith('/')) path else "/$path"
        return baseUrl + UrlUtil.encodePath(normalized)
    }

    private fun normalizeBaseUrl(url: String): String {
        var value = url.trim()
        if (!value.startsWith("http://", true) && !value.startsWith("https://", true)) {
            value = "https://$value"
        }
        return value.trimEnd('/')
    }

    private fun pathOf(href: String): String {
        val raw = if (href.startsWith("http://", true) || href.startsWith("https://", true)) {
            val schemeEnd = href.indexOf("://")
            val slash = href.indexOf('/', schemeEnd + 3)
            if (slash >= 0) href.substring(slash) else "/"
        } else {
            href
        }
        val path = raw.substringBefore('?').substringBefore('#')
        if (basePath.isNotEmpty() && path.startsWith(basePath)) {
            val rest = path.removePrefix(basePath)
            return if (rest.isEmpty()) "/" else rest
        }
        return path
    }

    private fun normalizedPath(path: String): String {
        val decoded = UrlUtil.decodePath(path)
        return if (decoded.endsWith('/')) decoded else "$decoded/"
    }

    private data class Response(val first: Int, val second: String)

    companion object {
        private const val TAG = "WebDavClient"
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val IPV4_PATTERN = Regex("""\d{1,3}(\.\d{1,3}){3}""")

        private var insecureContext: SSLContext? = null

        private fun insecureSslContext(): SSLContext {
            insecureContext?.let { return it }
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val context = SSLContext.getInstance("TLS")
            context.init(null, trustAll, SecureRandom())
            insecureContext = context
            return context
        }
    }
}
