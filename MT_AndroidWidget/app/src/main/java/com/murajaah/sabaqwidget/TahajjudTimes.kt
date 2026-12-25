package com.murajaah.sabaqwidget

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

internal object TahajjudTimes {
    val zone = ZoneId.of("Asia/Kuala_Lumpur")
    val zones = listOf("WLY01", "SGR01")
    val leadOptions = listOf(10, 15, 20, 30)
    val zoneNames = listOf("Kuala Lumpur / Putrajaya", "Sepang / Petaling (Selangor)")
    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mac" to 3, "mar" to 3, "apr" to 4,
        "mei" to 5, "may" to 5, "jun" to 6, "jul" to 7, "ogo" to 8,
        "ogos" to 8, "aug" to 8, "sep" to 9, "okt" to 10, "oct" to 10,
        "nov" to 11, "dis" to 12, "dec" to 12
    )
    internal data class Plan(val dawn: ZonedDateTime, val wake: ZonedDateTime)
    internal data class Motivation(val text: String, val source: String)
    private val motivations = listOf(
        Motivation("Allah praises those who rise from their beds to call upon Him with fear and hope.", "Quran 32:16"),
        Motivation("Night prayer is the best prayer after the obligatory prayers.", "Sahih Muslim 1163a"),
        Motivation("Small deeds, done consistently, are among the deeds most beloved to Allah.", "Sahih al-Bukhari 6464"),
        Motivation("The last third of the night is an opportunity to ask Allah and seek His forgiveness.", "Sahih al-Bukhari 1145"),
        Motivation("The Prophet was commanded to rise during the night for additional prayer.", "Quran 17:79"),
        Motivation("No soul knows the joy kept in store for the righteous who worship Allah.", "Quran 32:16–17"),
        Motivation("The servants of the Most Merciful spend part of their night standing and prostrating.", "Quran 25:64"),
        Motivation("The righteous seek Allah's forgiveness before dawn.", "Quran 51:17–18"),
        Motivation("Night worshippers hope for the mercy of their Lord and remember the Hereafter.", "Quran 39:9"),
        Motivation("Night worship helps give Quran recitation greater focus.", "Quran 73:6"),
        Motivation("Recite whatever is manageable for you.", "Quran 73:20"),
        Motivation("Every night has a time when Allah answers supplication for goodness.", "Sahih Muslim 757a"),
        Motivation("The Prophet prayed at night out of gratitude to Allah.", "Sahih al-Bukhari 1130"),
        Motivation("Remembering Allah, making wudu and praying undo the three knots of sleep.", "Sahih al-Bukhari 1142"),
        Motivation("Night prayer is performed in pairs of rak'ahs. Start with two.", "Sahih al-Bukhari 990"),
        Motivation("Begin night prayer with two short rak'ahs.", "Sahih Muslim 768"),
        Motivation("Worship at the end of the night is witnessed and is preferable.", "Sahih Muslim 755a"),
        Motivation("If you sincerely intend night prayer and sleep overcomes you, your intention is recorded.", "Sunan an-Nasa'i 1787"),
        Motivation("Spouses who pray two rak'ahs together at night are recorded among those who remember Allah abundantly.", "Sunan Abi Dawud 1451"),
        Motivation("Prophet Dawud divided the night between rest and worship; his prayer was especially beloved to Allah.", "Sahih al-Bukhari 1131")
    )
    fun motivation(date: LocalDate): Motivation = motivations[Math.floorMod(date.toEpochDay(), motivations.size.toLong()).toInt()]

    fun parseDate(value: String): LocalDate {
        val parts = value.trim().split("-")
        require(parts.size == 3)
        return LocalDate.of(parts[2].toInt(), months.getValue(parts[1].lowercase(Locale.ROOT)), parts[0].toInt())
    }
    private fun validDawn(date: LocalDate, epoch: Long): Boolean {
        val local = Instant.ofEpochSecond(epoch).atZone(zone)
        return local.toLocalDate() == date &&
            local.toLocalTime() >= LocalTime.of(3, 0) && local.toLocalTime() < LocalTime.of(8, 0)
    }
    fun parseJakim(body: String, expectedZone: String): Map<LocalDate, Long> {
        val json = JSONObject(body)
        require(json.getString("zone") == expectedZone && json.getString("status") == "OK!")
        val rows = json.getJSONArray("prayerTime")
        return buildMap {
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val date = parseDate(row.getString("date"))
                val epoch = date.atTime(LocalTime.parse(row.getString("fajr"))).atZone(zone).toEpochSecond()
                require(validDawn(date, epoch))
                put(date, epoch)
            }
        }.also { require(it.isNotEmpty()) }
    }
    fun parseMirror(body: String, expectedZone: String, month: YearMonth): Map<LocalDate, Long> {
        val json = JSONObject(body)
        require(json.getString("zone") == expectedZone && json.getInt("year") == month.year &&
            json.getInt("month_number") == month.monthValue)
        val rows = json.getJSONArray("prayers")
        return buildMap {
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val date = month.atDay(row.getInt("day"))
                val epoch = row.getLong("fajr")
                require(validDawn(date, epoch))
                put(date, epoch)
            }
        }.also { require(it.isNotEmpty()) }
    }
    fun next(now: ZonedDateTime, dates: Map<LocalDate, Long>, lead: Int): Plan? {
        require(lead in leadOptions)
        val localNow = now.withZoneSameInstant(zone)
        val today = localNow.toLocalDate()
        val todayEpoch = dates[today]?.takeIf { validDawn(today, it) } ?: return null
        val todayDawn = Instant.ofEpochSecond(todayEpoch).atZone(zone)
        val date = if (localNow.isBefore(todayDawn)) today else today.plusDays(1)
        val epoch = dates[date]?.takeIf { validDawn(date, it) } ?: return null
        val dawn = Instant.ofEpochSecond(epoch).atZone(zone)
        return Plan(dawn, dawn.minusMinutes(lead.toLong()))
    }
}
