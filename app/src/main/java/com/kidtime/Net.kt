package com.kidtime

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Простая работа с Firebase Realtime Database через REST. */
object Net {
    private fun base(c: Context): String =
        Prefs.get(c, "db").trim().trimEnd('/') + "/f/" + Prefs.get(c, "code").trim()

    private fun req(url: String, method: String, body: String? = null): String? {
        return try {
            val cn = URL(url).openConnection() as HttpURLConnection
            cn.requestMethod = method
            cn.connectTimeout = 8000
            cn.readTimeout = 8000
            if (body != null) {
                cn.doOutput = true
                cn.setRequestProperty("Content-Type", "application/json")
                cn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = cn.responseCode
            val text = if (code in 200..299) cn.inputStream.bufferedReader().use { it.readText() } else null
            cn.disconnect()
            text
        } catch (e: Exception) {
            null
        }
    }

    private fun obj(r: String?): JSONObject? {
        if (r == null || r.isBlank() || r == "null") return null
        return try { JSONObject(r) } catch (e: Exception) { null }
    }

    fun getState(c: Context): JSONObject? = obj(req(base(c) + "/state.json", "GET"))
    fun putState(c: Context, o: JSONObject): String? = req(base(c) + "/state.json", "PUT", o.toString())
    fun postCmd(c: Context, o: JSONObject): String? = req(base(c) + "/cmd.json", "POST", o.toString())
    fun getCmds(c: Context): JSONObject? = obj(req(base(c) + "/cmd.json", "GET"))
    fun delCmd(c: Context, key: String): String? = req(base(c) + "/cmd/" + key + ".json", "DELETE")
}
