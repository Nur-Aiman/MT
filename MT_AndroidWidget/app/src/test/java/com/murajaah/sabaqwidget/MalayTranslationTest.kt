package com.murajaah.sabaqwidget

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MalayTranslationTest {
    private fun target(chapter: Int = 2) = JSONObject("""
        {"chapterNumber":$chapter,"page":17,"ayahs":[{"number":110,"text":"Arabic 110"},{"number":111,"text":"Arabic 111"}]}
    """.trimIndent())

    private fun response(edition: String = "ms.basmeih", page: Int = 17, duplicate:Boolean = false) = JSONObject("""
        {"data":{"number":$page,"edition":{"identifier":"$edition","language":"ms"},"ayahs":[
          {"surah":{"number":3},"numberInSurah":110,"text":"Wrong chapter"},
          {"surah":{"number":2},"numberInSurah":111,"text":"Maksud 111"},
          {"surah":{"number":2},"numberInSurah":110,"text":"Maksud 110"}
          ${if (duplicate) """,{"surah":{"number":2},"numberInSurah":110,"text":"Duplicate"}""" else ""}
        ]}}
    """.trimIndent())

    @Test fun matchesByChapterAndVerseEvenWhenReordered() {
        val sabaq = target()
        MalayTranslation.applyPage(sabaq,response())
        assertEquals("Maksud 110",sabaq.getJSONArray("ayahs").getJSONObject(0).getString("translationMs"))
        assertEquals("Maksud 111",sabaq.getJSONArray("ayahs").getJSONObject(1).getString("translationMs"))
        assertEquals("Arabic 110",sabaq.getJSONArray("ayahs").getJSONObject(0).getString("text"))
        assertTrue(MalayTranslation.complete(sabaq))
    }

    @Test fun refusesWrongEditionOrPageAndDuplicateAyah() {
        for (bad in listOf(response(edition="id.indonesian"),response(page=18),response(duplicate=true))) {
            val sabaq = target()
            assertTrue(runCatching { MalayTranslation.applyPage(sabaq,bad) }.isFailure)
            assertFalse(MalayTranslation.complete(sabaq))
            assertFalse(sabaq.getJSONArray("ayahs").getJSONObject(0).has("translationMs"))
        }
    }

    @Test fun cachedTranslationsRequireSameChapterVerseAndArabic() {
        val old=target()
        MalayTranslation.applyPage(old,response())
        val payload=JSONObject().put("sabaq",old).toString()
        val same=target()
        MalayTranslation.copyCached(same,payload)
        assertTrue(MalayTranslation.complete(same))
        val wrongChapter=target(3)
        MalayTranslation.copyCached(wrongChapter,payload)
        assertFalse(MalayTranslation.complete(wrongChapter))
        val changed=target()
        changed.getJSONArray("ayahs").getJSONObject(0).put("text","Different Arabic")
        MalayTranslation.copyCached(changed,payload)
        assertFalse(changed.getJSONArray("ayahs").getJSONObject(0).has("translationMs"))
        assertEquals("Maksud 111",changed.getJSONArray("ayahs").getJSONObject(1).getString("translationMs"))
    }

    @Test fun missingTranslationNeverBorrowedFromAnotherChapter() {
        val sabaq=target(3)
        MalayTranslation.applyPage(sabaq,response())
        assertEquals("Wrong chapter",sabaq.getJSONArray("ayahs").getJSONObject(0).getString("translationMs"))
        assertFalse(sabaq.getJSONArray("ayahs").getJSONObject(1).has("translationMs"))
        assertFalse(MalayTranslation.complete(sabaq))
    }
}
