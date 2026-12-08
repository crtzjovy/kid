package com.vyrel.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray

object Prefs {
    private lateinit var sp: SharedPreferences

    var dark by mutableStateOf(true)
        private set
    var country by mutableStateOf("world")
        private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("vyrel", Context.MODE_PRIVATE)
        dark = sp.getBoolean("dark", true)
        country = sp.getString("country", "world") ?: "world"
    }

    fun setDark(v: Boolean) { dark = v; sp.edit().putBoolean("dark", v).apply() }
    fun setCountry(v: String) { country = v; sp.edit().putString("country", v).apply() }

    var userID: Int
        get() = sp.getInt("userID", 0)
        set(v) { sp.edit().putInt("userID", v).apply() }

    fun clearUser() { sp.edit().remove("userID").apply() }

    var auddToken: String
        get() = (sp.getString("auddToken", "") ?: "").trim()
        set(v) { sp.edit().putString("auddToken", v.trim()).apply() }

    fun loadRecent(): List<String> {
        return try {
            val a = JSONArray(sp.getString("recent", "[]"))
            (0 until a.length()).map { a.getString(it) }
        } catch (e: Exception) { emptyList() }
    }

    private fun storeRecent(l: List<String>) {
        val a = JSONArray()
        l.forEach { a.put(it) }
        sp.edit().putString("recent", a.toString()).apply()
    }

    fun saveRecent(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        val l = loadRecent().filter { !it.equals(t, ignoreCase = true) }.toMutableList()
        l.add(0, t)
        storeRecent(l.take(12))
    }

    fun removeRecent(q: String) = storeRecent(loadRecent().filter { it != q })
    fun clearRecent() = storeRecent(emptyList())
}
