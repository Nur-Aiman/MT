package com.murajaah.sabaqwidget

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.LocalTime

class TahajjudTimesTest {
    private val today = LocalDate.of(2026,12,31)
    private val tomorrow = today.plusDays(1)
    private fun dawn(date: LocalDate, h: Int, m: Int) = date.atTime(h,m).atZone(TahajjudTimes.zone).toEpochSecond()
    private val times = mapOf(today to dawn(today,6,9), tomorrow to dawn(tomorrow,6,10))
    private fun now(day: LocalDate,h: Int,m: Int) = day.atTime(h,m).atZone(TahajjudTimes.zone)
    @Test fun eveningShowsNextCalendarDayAcrossNewYear() {
        val next = TahajjudTimes.next(now(today,21,0),times,15)!!
        assertEquals(tomorrow,next.dawn.toLocalDate())
        assertEquals(LocalTime.of(6,10),next.dawn.toLocalTime())
        assertEquals(LocalTime.of(5,55),next.wake.toLocalTime())
    }
    @Test fun afterMidnightStillShowsUpcomingSubuh() {
        val next = TahajjudTimes.next(now(tomorrow,0,5),times,20)!!
        assertEquals(tomorrow,next.dawn.toLocalDate())
        assertEquals(LocalTime.of(5,50),next.wake.toLocalTime())
    }
    @Test fun neverReusesYesterdayOrGuessesMissingTimes() {
        assertNull(TahajjudTimes.next(now(today,23,59),mapOf(today to times.getValue(today)),15))
        assertNull(TahajjudTimes.next(now(tomorrow,2,0),mapOf(today to times.getValue(today)),15))
        assertNull(TahajjudTimes.next(now(tomorrow,6,10),times,15))
    }
    @Test fun parsesOfficialMalayMonthNamesAndExactZone() {
        val json = """{"zone":"WLY01","status":"OK!","prayerTime":[{"date":"31-Dis-2026","fajr":"06:09:00"},{"date":"01-Jan-2027","fajr":"06:10:00"}]}"""
        assertEquals(times,TahajjudTimes.parseJakim(json,"WLY01"))
        assertThrows(IllegalArgumentException::class.java) { TahajjudTimes.parseJakim(json,"SGR01") }
        assertEquals(LocalDate.of(2026,8,4),TahajjudTimes.parseDate("04-Ogos-2026"))
        assertEquals(LocalDate.of(2026,3,4),TahajjudTimes.parseDate("04-Mac-2026"))
    }
    @Test fun validatesMirrorYearMonthZoneAndTimestamp() {
        val json = """{"zone":"WLY01","year":2027,"month_number":1,"prayers":[{"day":1,"fajr":${dawn(tomorrow,6,10)}}]}"""
        assertEquals(mapOf(tomorrow to times.getValue(tomorrow)),TahajjudTimes.parseMirror(json,"WLY01",YearMonth.of(2027,1)))
        assertThrows(IllegalArgumentException::class.java) { TahajjudTimes.parseMirror(json,"SGR01",YearMonth.of(2027,1)) }
        assertThrows(IllegalArgumentException::class.java) { TahajjudTimes.parseMirror(json,"WLY01",YearMonth.of(2026,1)) }
        val invalid = json.replace(dawn(tomorrow,6,10).toString(),dawn(today,6,9).toString())
        assertThrows(IllegalArgumentException::class.java) { TahajjudTimes.parseMirror(invalid,"WLY01",YearMonth.of(2027,1)) }
    }
    @Test fun quoteRotatesDailyAndRepeatsEveryTwentyDays() {
        val list=(0L..19L).map { TahajjudTimes.motivation(today.plusDays(it)) }
        assertEquals(20,list.distinct().size)
        assertEquals(list.first(),TahajjudTimes.motivation(today.plusDays(20)))
        assertTrue(list.all { it.source.isNotBlank() && it.text.isNotBlank() })
    }
}
