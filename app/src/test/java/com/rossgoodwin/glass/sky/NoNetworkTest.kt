package com.rossgoodwin.glass.sky

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/*
 * The glass's drawing code makes no network call. sky/ draws what it is handed: the sky from arithmetic, the readings
 * from a holder the app's sources fill (Readings). This reads every file in sky/ and fails on:
 *   - an import from java.net, javax.net, android.net, okhttp or any other network library
 *   - a class that opens a connection, named in full or in short
 *   - a web address
 */
class NoNetworkTest {
    private val sky = File("src/main/java/com/rossgoodwin/glass/sky")

    @Test fun skyImportsNoNetwork() {
        val files = sky.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
        assertTrue("run from the app module; sky/ holds the glass", files.size >= 10)
        val imports = Regex("^\\s*import\\s+(java\\.net|javax\\.net|android\\.net|android\\.webkit|okhttp3?|com\\.squareup\\.okhttp3?|okio|retrofit2?|io\\.ktor|com\\.android\\.volley|org\\.apache\\.http|java\\.nio\\.channels|android\\.app\\.DownloadManager)\\b")
        val calls = Regex("\\b(java\\.net|javax\\.net|android\\.net|okhttp3?)\\.|\\b(HttpURLConnection|HttpsURLConnection|URLConnection|OkHttpClient|HttpClient|Socket|ServerSocket|DatagramSocket|SocketChannel|WebSocket|WebView|DownloadManager|ConnectivityManager|InetAddress)\\b|\\bURL\\s*\\(|\\bURI\\s*\\(|openConnection|openStream\\s*\\(|https?://|wss?://")
        val hits = ArrayList<String>()
        for (f in files) f.readLines().forEachIndexed { i, l ->
            if (imports.containsMatchIn(l) || calls.containsMatchIn(l)) hits.add("${f.path}:${i + 1}: ${l.trim().take(120)}")
        }
        assertTrue("sky/ makes no network call; these lines reach for one:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
