package com.vyrel.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

// Small helpers for the free web services Vyrel uses (Deezer, Apple charts, LRCLIB, Internet Archive, ccMixter, AudD).
object Net {
    const val USER_AGENT = "Vyrel/1.0 (Android music library)"

    fun enc(s: String): String =
        URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

    fun open(url: String, timeoutMs: Int): HttpURLConnection {
        var current = url
        for (i in 0 until 6) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", USER_AGENT)
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrEmpty()) throw IOException("Bad redirect")
                current = URL(URL(current), loc).toString()
                continue
            }
            if (code >= 400) {
                c.disconnect()
                throw IOException("HTTP $code")
            }
            return c
        }
        throw IOException("Too many redirects")
    }

    suspend fun data(url: String, timeoutMs: Int = 10000): ByteArray = withContext(Dispatchers.IO) {
        val c = open(url, timeoutMs)
        try {
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun json(url: String, timeoutMs: Int = 10000): Any {
        val t = String(data(url, timeoutMs), Charsets.UTF_8).trim()
        return if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
    }

    fun str(d: JSONObject?, key: String): String {
        if (d == null || !d.has(key) || d.isNull(key)) return ""
        val v = d.get(key)
        if (v is JSONArray) return if (v.length() > 0) v.get(0).toString() else ""
        return v.toString()
    }

    fun dict(o: Any?): JSONObject? = o as? JSONObject

    fun array(o: Any?): List<JSONObject> {
        if (o !is JSONArray) return emptyList()
        val out = ArrayList<JSONObject>()
        for (i in 0 until o.length()) {
            val x = o.opt(i)
            if (x is JSONObject) out.add(x)
        }
        return out
    }

    fun isOfflineError(e: Throwable): Boolean =
        e is UnknownHostException || e is SocketTimeoutException || e is ConnectException || e is NoRouteToHostException

    fun friendlyError(e: Throwable): String {
        if (isOfflineError(e)) return "No internet connection. Check Wi-Fi or mobile data and try again."
        return "The service did not answer (${e.message ?: e.javaClass.simpleName}). Try again in a moment."
    }
}
