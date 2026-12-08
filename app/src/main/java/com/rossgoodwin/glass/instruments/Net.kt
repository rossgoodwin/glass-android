package com.rossgoodwin.glass.instruments

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** One GET: the address and every header the app sets. The instruments' sources ask through this and nothing else. */
fun interface Net {
    @Throws(IOException::class)
    fun get(url: String, headers: Map<String, String>): Reply
}

/** An answer: its status, its bytes, and its headers by lower-case name. */
class Reply(val code: Int, val body: ByteArray, val headers: Map<String, String> = emptyMap()) {
    fun header(name: String): String? = headers[name.lowercase()]
}

/*
 * The app's one way out for the instruments: a plain GET that keeps nothing. No cookie is sent or taken (nothing here
 * installs a cookie store), nothing is cached on the phone, and a redirect is not followed, so a request only ever
 * reaches the address it names. Every source sets its own User-Agent, so the system's default one, which names the
 * phone's model and Android's version, never goes out.
 */
object Http : Net {
    private const val MAX = 4 * 1024 * 1024

    override fun get(url: String, headers: Map<String, String>): Reply {
        require(headers.keys.any { it.equals("User-Agent", true) }) { "every request names its own User-Agent" }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "GET"
            c.connectTimeout = 15000; c.readTimeout = 15000
            c.useCaches = false; c.instanceFollowRedirects = false
            for ((k, v) in headers) c.setRequestProperty(k, v)
            val code = c.responseCode
            val body = if (code == 200) c.inputStream.use { s ->
                val out = ByteArrayOutputStream(); val buf = ByteArray(16384)
                while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > MAX) throw IOException("too long") }
                out.toByteArray()
            } else ByteArray(0)
            val heads = HashMap<String, String>()
            for ((k, v) in c.headerFields) if (k != null && v.isNotEmpty()) heads[k.lowercase()] = v.last()
            return Reply(code, body, heads)
        } finally { c.disconnect() }
    }
}
