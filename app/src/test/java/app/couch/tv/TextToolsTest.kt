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

class RatingTest {
    @Test
    fun aFewVotesAreNotAScore() {
        assertEquals(0.0, TextTools.tmdbScore(10.0, 1), 0.0)
        assertEquals(0.0, TextTools.tmdbScore(9.0, 19), 0.0)
        assertEquals(7.4, TextTools.tmdbScore(7.4, 1200), 0.0)
    }

    @Test
    fun perfectTensAreDropped() {
        assertEquals(0.0, TextTools.believableRating(10.0), 0.0)
        assertEquals(8.6, TextTools.believableRating(8.6), 0.0)
        assertEquals(0.0, TextTools.believableRating(0.0), 0.0)
    }
}

class QualityTest {

    @Test
    fun describesAVersionInOneLine() {
        assertEquals(
            "1080p · HEVC · Dolby Digital 5.1 · 6.2 Mbps",
            TextTools.qualityLine(1920, 1080, "hevc", "ac3", 6, 6200),
        )
        assertEquals("4K · H.264 · AAC stereo", TextTools.qualityLine(3840, 2160, "h264", "aac", 2, 0))
    }

    @Test
    fun wideFilmsStillCountAsTheirResolution() {
        assertEquals("1080p", TextTools.resolutionLabel(1920, 800))
        assertEquals("720p", TextTools.resolutionLabel(1280, 536))
        assertEquals("4K", TextTools.resolutionLabel(3840, 1600))
    }

    @Test
    fun nothingKnownMeansNoLine() {
        assertEquals(null, TextTools.qualityLine(0, 0, null, null, 0, 0))
        assertEquals("850 kbps", TextTools.qualityLine(0, 0, null, null, 0, 850))
    }

    @Test
    fun soundTimingReadsNaturally() {
        assertEquals("In sync", TextTools.audioOffsetLabel(0))
        assertEquals("Sound 0.1 s earlier", TextTools.audioOffsetLabel(-100))
        assertEquals("Sound 0.15 s later", TextTools.audioOffsetLabel(150))
        assertEquals("Sound 1 s later", TextTools.audioOffsetLabel(1000))
        assertEquals("Sound 0.05 s earlier", TextTools.audioOffsetLabel(-50))
    }
}
