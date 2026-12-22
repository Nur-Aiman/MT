package com.murajaah.sabaqwidget

import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Match Basmeih translations by chapter AND ayah number, never by array position. */
internal object MalayTranslation {
    const val EDITION = "ms.basmeih"
    private const val KEY = "translationMs"

    fun fetchPage(page: Int): JSONObject {
        require(page in 1..604)
        // This public request contains only the Quran page number, no account or token.
        val conn = URL("https://api.alquran.cloud/v1/page/$page/$EDITION").openConnection() as HttpsURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            check(conn.responseCode == 200)
            return JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    fun applyPage(sabaq: JSONObject, response: JSONObject) {
        val page = sabaq.getInt("page")
        val chapter = sabaq.getInt("chapterNumber")
        require(page in 1..604 && chapter in 1..114)
        val data = response.getJSONObject("data")
        require(data.getInt("number") == page)
        val edition = data.getJSONObject("edition")
        require(edition.getString("identifier") == EDITION && edition.getString("language") == "ms")
        val translations = mutableMapOf<Pair<Int, Int>, String>()
        val ayahs = data.getJSONArray("ayahs")
        for (i in 0 until ayahs.length()) {
            val ayah = ayahs.getJSONObject(i)
            val key = ayah.getJSONObject("surah").getInt("number") to ayah.getInt("numberInSurah")
            val text = ayah.getString("text").trim()
            require(key.first in 1..114 && key.second in 1..286 && text.isNotBlank() && text != "null")
            require(translations.put(key, text) == null) { "Duplicate source ayah" }
        }
        // Only after validating the entire source do we modify this payload.
        val wanted = sabaq.getJSONArray("ayahs")
        for (i in 0 until wanted.length()) {
            val ayah = wanted.getJSONObject(i)
            translations[chapter to ayah.getInt("number")]?.let { ayah.put(KEY, it) }
        }
    }

    fun copyCached(sabaq: JSONObject, oldPayload: String?) {
        val old = runCatching { JSONObject(oldPayload ?: "{}").optJSONObject("sabaq") }.getOrNull() ?: return
        if (old.optInt("chapterNumber") != sabaq.optInt("chapterNumber")) return
        val prior = old.optJSONArray("ayahs") ?: return
        val known = mutableMapOf<Pair<Int, String>, String>()
        for (i in 0 until prior.length()) {
            val a = prior.optJSONObject(i) ?: continue
            val translated = a.optString(KEY)
            if (translated.isNotBlank() && translated != "null") known[a.optInt("number") to a.optString("text")] = translated
        }
        val wanted = sabaq.getJSONArray("ayahs")
        for (i in 0 until wanted.length()) {
            val a = wanted.getJSONObject(i)
            known[a.getInt("number") to a.getString("text")]?.let { a.put(KEY, it) }
        }
    }

    fun complete(sabaq: JSONObject): Boolean {
        val verses = sabaq.getJSONArray("ayahs")
        return (0 until verses.length()).all { index ->
            val text = verses.getJSONObject(index).optString(KEY)
            text.isNotBlank() && text != "null"
        }
    }
}
