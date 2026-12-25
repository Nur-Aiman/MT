package com.murajaah.sabaqwidget

import android.content.Context
import org.json.JSONObject
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import javax.net.ssl.HttpsURLConnection

internal object TahajjudStore {
    private fun prefs(c: Context) = c.getSharedPreferences("tahajjud_widget", Context.MODE_PRIVATE)
    fun selectedZone(c: Context) = prefs(c).getString("zone", "WLY01").takeIf { it in TahajjudTimes.zones } ?: "WLY01"
    fun lead(c: Context) = prefs(c).getInt("lead", 15).takeIf { it in TahajjudTimes.leadOptions } ?: 15
    fun configure(c: Context, zone: String, lead: Int) {
        require(zone in TahajjudTimes.zones && lead in TahajjudTimes.leadOptions)
        prefs(c).edit().putString("zone", zone).putInt("lead", lead).apply()
    }
    fun dates(c: Context, zone: String): Map<LocalDate, Long> {
        return runCatching {
            val j = JSONObject(prefs(c).getString("dates_$zone", "{}") ?: "{}")
            j.keys().asSequence().associate { LocalDate.parse(it) to j.getLong(it) }
        }.getOrDefault(emptyMap())
    }
    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpsURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("Accept", "application/json")
        return try {
            check(conn.responseCode == 200)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { conn.disconnect() }
    }
    // Public timetable only. No account data, tracker token, GPS, or credentials are transmitted.
    fun refresh(c: Context, force: Boolean): Boolean {
        val zone = selectedZone(c)
        val today = ZonedDateTime.now(TahajjudTimes.zone).toLocalDate()
        val need = listOf(today, today.plusDays(1), today.plusDays(7))
        val p = prefs(c)
        val dates = dates(c, zone).toMutableMap()
        val lastAttempt = p.getLong("attempt_$zone", 0)
        val now = System.currentTimeMillis()
        // Once per day when cached, or every two hours for missing days. Manual refresh bypasses this.
        val interval = if (need.all { it in dates }) 24*60*60*1000L else 2*60*60*1000L
        if (!force && now - lastAttempt in 0 until interval) return dates.containsKey(today) && dates.containsKey(today.plusDays(1))
        p.edit().putLong("attempt_$zone", now).apply()
        val fresh = runCatching {
            TahajjudTimes.parseJakim(get("https://www.e-solat.gov.my/index.php?r=esolatApi/takwimsolat&period=year&zone=$zone"), zone)
        }.getOrNull()
        if (fresh != null) dates.putAll(fresh)
        // A published month beyond the current calendar year may not exist in e-Solat's year response.
        // Fall back to Waktu Solat's public JAKIM-sourced, month-specific calendar for missing days.
        val fallback = need.filter { (fresh == null || it !in fresh) && (force || it !in dates || fresh == null) }
            .map { YearMonth.from(it) }.distinct()
        for (m in fallback) {
            runCatching {
                val result = TahajjudTimes.parseMirror(get("https://api.waktusolat.app/v2/solat/$zone?year=${m.year}&month=${m.monthValue}"), zone, m)
                // Do not overwrite direct JAKIM results.
                for ((day, time) in result) if (fresh == null || day !in fresh) dates[day] = time
            }
        }
        val compact = JSONObject()
        dates.filterKeys { !it.isBefore(today.minusDays(1)) && !it.isAfter(today.plusYears(1)) }
            .forEach { (date, epoch) -> compact.put(date.toString(), epoch) }
        // Cache under the requested zone, even if settings changed while the request ran.
        p.edit().putString("dates_$zone", compact.toString()).apply()
        return dates.containsKey(today) && dates.containsKey(today.plusDays(1))
    }
}
