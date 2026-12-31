package io.aetherwake.sky

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LocalizationTest {
    private val cjk = Regex("[\\u4e00-\\u9fff]")

    @Test fun languageResolutionHandlesChineseAndFallsBackToEnglish() {
        assertEquals(AppLanguage.ZH, AppLanguage.fromLanguageTag("zh"))
        assertEquals(AppLanguage.ZH, AppLanguage.fromLanguageTag("zh-CN"))
        assertEquals(AppLanguage.ZH, AppLanguage.fromLanguageTag("zh-TW"))
        assertEquals(AppLanguage.ZH, AppLanguage.fromLanguageTag("ZH-Hans-SG"))
        assertEquals(AppLanguage.ZH, AppLanguage.fromLocale(Locale.SIMPLIFIED_CHINESE))
        assertEquals(AppLanguage.ZH, AppLanguage.fromLocale(Locale.TRADITIONAL_CHINESE))

        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("en"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("en-US"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("ja-JP"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("fr-FR"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag(""))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag(null))
        assertEquals(AppLanguage.EN, AppLanguage.fromLocale(Locale.US))
        assertEquals(AppLanguage.EN, AppLanguage.fromLocale(Locale.JAPAN))
        assertEquals(AppLanguage.EN, AppLanguage.fromLocale(null))
    }

    @Test fun allChaptersHaveDistinctLocalizedTitlesWithoutCjkInEnglish() {
        assertEquals(18, GameChapter.entries.size)
        for (chapter in GameChapter.entries) {
            val zh = chapter.title(AppLanguage.ZH)
            val en = chapter.title(AppLanguage.EN)
            assertTrue("empty ZH title for $chapter", zh.isNotBlank())
            assertTrue("empty EN title for $chapter", en.isNotBlank())
            assertNotEquals("unchanged EN title for $chapter", zh, en)
            assertFalse("CJK leaked in EN chapter title '$en'", cjk.containsMatchIn(en))
            assertTrue("expected CJK in ZH chapter title '$zh'", cjk.containsMatchIn(zh))
        }
    }

    @Test fun fullEnglishCampaignEmitsZeroCjkCharactersAndReusesInstructions() {
        val g = Game(AppLanguage.EN)
        g.start(GameChapter.NIGHT)
        var seenObjectives = 0
        var previous = ""
        var repeats = 0
        while (!g.menu && g.time < Game.DURATION) {
            g.step(1f / 24f, g.demoAimX, g.demoAimY, false, true)
            val obj = g.objective
            if (obj.isNotEmpty()) {
                seenObjectives++
                assertFalse("CJK leaked in EN objective at t=${g.time}: '$obj'", cjk.containsMatchIn(obj))
            }
            val inst = g.instruction
            if (inst.isNotEmpty()) {
                assertFalse("CJK leaked in EN instruction at t=${g.time}: '$inst'", cjk.containsMatchIn(inst))
            }
            if (inst == previous && (inst.endsWith("s") || inst.startsWith("Sky-Lock ") ||
                    inst.startsWith("Starboard Guns") || inst.startsWith("Destroy Corvette"))) {
                assertSame(inst, previous)
                repeats++
            }
            previous = inst
        }
        assertTrue("expected active EN objectives throughout campaign", seenObjectives > 200)
        assertTrue("expected zero-alloc repeated EN instructions", repeats > 0)
        assertEquals(GamePhase.WON, g.phase)
        assertFalse("CJK leaked in EN win objective '${g.objective}'", cjk.containsMatchIn(g.objective))
    }

    @Test fun liveLanguageSwitchUpdatesObjectiveWithoutResettingState() {
        val g = Game(AppLanguage.ZH)
        g.start(GameChapter.PASS)
        val before = g.time
        repeat(60) { g.step(1f / 60f, g.demoAimX, g.demoAimY, false, true) }
        assertTrue(g.time > before)
        val zhObj = g.objective
        assertTrue("expected ZH objective during PASS: '$zhObj'", cjk.containsMatchIn(zhObj))

        val savedTime = g.time
        val savedScore = g.score
        g.language = AppLanguage.EN
        repeat(2) { g.step(1f / 60f, g.demoAimX, g.demoAimY, false, true) }
        val enObj = g.objective
        assertTrue("expected EN objective after live switch: '$enObj'", enObj.isNotBlank())
        assertFalse("CJK leaked after live switch to EN: '$enObj'", cjk.containsMatchIn(enObj))
        assertTrue("time should advance continuously", g.time > savedTime)
        assertTrue("score should not reset", g.score >= savedScore)

        g.language = AppLanguage.ZH
        repeat(2) { g.step(1f / 60f, g.demoAimX, g.demoAimY, false, true) }
        assertTrue("expected ZH objective after switching back: '${g.objective}'", cjk.containsMatchIn(g.objective))
    }
}
