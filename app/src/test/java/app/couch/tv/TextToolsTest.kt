package app.couch.tv

import app.couch.tv.data.TextTools
import app.couch.tv.data.TitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs on GitHub before every build is published. A failure here stops a broken build from reaching the TV. */
class TextToolsTest {

    @Test
    fun subtitlesMoveLaterAndSooner() {
        val srt = "1\n00:00:01,500 --> 00:00:03,000\nHello\n"
        assertEquals("1\n00:00:02,000 --> 00:00:03,500\nHello\n", TextTools.shiftSrt(srt, 500))
        assertEquals("1\n00:00:00,500 --> 00:00:02,000\nHello\n", TextTools.shiftSrt(srt, -1000))
    }

    @Test
    fun subtitlesNeverGoBelowZero() {
        assertEquals("00:00:00,000 --> 00:00:00,500", TextTools.shiftSrt("00:00:01,000 --> 00:00:02,500", -2000))
    }

    @Test
    fun subtitlesCrossTheHour() {
        assertEquals("01:00:00,200", TextTools.shiftSrt("00:59:59,700", 500))
    }

    @Test
    fun catchUpTimes() {
        assertEquals("2026-12-08:20-00", TextTools.catchupStart("2026-12-08 20:00:00"))
        assertEquals("2026-12-08:07-05", TextTools.catchupStart("2026-12-08 7:05:00"))
    }

    @Test
    fun typosAreCounted() {
        assertEquals(0, TextTools.typoDistance("breaking", "breaking", 2))
        assertEquals(1, TextTools.typoDistance("brekaing", "breaking", 2))
        assertEquals(1, TextTools.typoDistance("braking", "breaking", 2))
        assertTrue(TextTools.typoDistance("matrix", "gladiator", 2) > 2)
    }

    private fun score(q: String, title: String) =
        TextTools.fuzzyScore(TitleParser.normalize(q).split(" "), TitleParser.normalize(title).split(" "))

    @Test
    fun closeMatchesAreFound() {
        assertTrue(score("brekaing bad", "Breaking Bad") > 0)
        assertTrue(score("intersteller", "Interstellar") > 0)
        assertTrue(score("godfathr", "The Godfather") > 0)
        assertTrue(score("breaking", "Breaking Bad") > score("brekaing", "Breaking Bad"))
    }

    @Test
    fun unrelatedTitlesAreNot() {
        assertEquals(0, score("matrix", "Gladiator"))
        assertEquals(0, score("dune", "June"))
        assertEquals(0, score("breaking bad", "Breaking Point"))
    }
}

class ProviderTest {
    private val day = 86_400_000L
    private fun acc(expiresMs: Long) = app.couch.tv.data.Account("Active", expiresMs / 1000, 1, 0, emptyList())

    @Test
    fun noNoteWhileThereIsTime() {
        assertEquals(null, app.couch.tv.data.Provider.expiryNote(acc(1_000_000_000_000L + 30 * day), 1_000_000_000_000L))
    }

    @Test
    fun noteInTheLastWeek() {
        val now = 1_000_000_000_000L
        assertTrue(app.couch.tv.data.Provider.expiryNote(acc(now + 3 * day - 1000), now)!!.contains("in 3 days"))
        assertTrue(app.couch.tv.data.Provider.expiryNote(acc(now + 3_600_000), now)!!.contains("today"))
        assertTrue(app.couch.tv.data.Provider.expiryNote(acc(now - day), now)!!.contains("ended"))
    }
}
