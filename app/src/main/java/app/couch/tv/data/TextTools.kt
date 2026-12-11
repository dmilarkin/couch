package app.couch.tv.data

/**
 * Small text helpers with no Android in them, so they can be checked by the unit tests that run
 * on GitHub before each build is published.
 */
object TextTools {

    /** Fewer TMDB votes than this and the average means little (one fan's 10 makes a "10.0"). */
    const val MIN_TMDB_VOTES = 20

    /** TMDB's score, or 0 when too few people have rated the title for it to mean anything. */
    fun tmdbScore(average: Double, votes: Int): Double = if (votes >= MIN_TMDB_VOTES && average > 0) average else 0.0

    /**
     * A provider's rating, or 0 when it can't be real: a perfect 10 only ever comes from a brand-new
     * title with a vote or two, so it's dropped rather than shown.
     */
    fun believableRating(r: Double): Double = if (r <= 0.0 || r >= 9.8) 0.0 else r

    private val SRT_TIME = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{3})""")

    /** Moves every timestamp in a subtitle file by ms (negative = sooner), never below zero. */
    fun shiftSrt(text: String, ms: Long): String {
        if (ms == 0L) return text
        return SRT_TIME.replace(text) { m ->
            val (h, mi, s, milli) = m.destructured
            val t = (((h.toLong() * 60 + mi.toLong()) * 60 + s.toLong()) * 1000 + milli.toLong() + ms).coerceAtLeast(0L)
            "%02d:%02d:%02d,%03d".format(t / 3_600_000, t / 60_000 % 60, t / 1000 % 60, t % 1000)
        }
    }

    /**
     * The start time of a recorded programme the way Xtream catch-up links want it:
     * "2026-12-08 20:00:00" becomes "2026-12-08:20-00".
     */
    fun catchupStart(start: String): String {
        val t = start.trim()
        val date = t.substringBefore(' ')
        val time = t.substringAfter(' ', "00:00").split(':')
        val hh = time.getOrNull(0)?.padStart(2, '0') ?: "00"
        val mm = time.getOrNull(1)?.padStart(2, '0') ?: "00"
        return "$date:$hh-$mm"
    }

    /**
     * Edit distance that also counts two swapped letters as one typo ("brekaing" for "breaking").
     * Gives up early and returns max + 1 once the distance is sure to exceed max.
     */
    fun typoDistance(a: String, b: String, max: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        val n = a.length
        val m = b.length
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            val t = prev2
            prev2 = prev
            prev = cur
            cur = t
        }
        return prev[m]
    }

    /** Typos allowed in a word of this length. */
    private fun allowed(len: Int) = when {
        len < 5 -> 0
        len < 8 -> 1
        else -> 2
    }

    /**
     * How well a search matches a title despite typos: 0 means no match, higher is closer.
     * Both are normalized words (see TitleParser.normalize). Every search word of three letters or
     * more has to match the start of some word in the title, within a typo or two.
     */
    fun fuzzyScore(query: List<String>, title: List<String>): Int {
        val words = query.filter { it.length >= 3 }
        if (words.isEmpty() || title.isEmpty()) return 0
        var score = 0
        for (q in words) {
            val max = allowed(q.length)
            var best = Int.MAX_VALUE
            for (w in title) {
                if (w.startsWith(q)) {
                    best = 0
                    break
                }
                if (max == 0) continue
                // Compare with the start of the title word, a letter longer or shorter too.
                for (len in (q.length - 1)..(q.length + 1)) {
                    if (len < 1 || len > w.length) continue
                    val d = typoDistance(q, w.substring(0, len), max)
                    if (d < best) best = d
                }
            }
            if (best > max) return 0
            score += 3 - best
        }
        return score
    }

    /** "1080p", "4K"... from the picture size. Wide films (1920x800) still count as 1080p. */
    fun resolutionLabel(width: Int, height: Int): String? = when {
        width >= 3200 || height >= 2000 -> "4K"
        width >= 2400 || height >= 1400 -> "1440p"
        width >= 1800 || height >= 1000 -> "1080p"
        width >= 1200 || height >= 700 -> "720p"
        height >= 560 -> "576p"
        height > 0 -> "${height}p"
        width > 0 -> "SD"
        else -> null
    }

    fun videoCodecLabel(codec: String?): String? = when (codec?.lowercase()?.trim()) {
        null, "" -> null
        "h264", "avc", "avc1" -> "H.264"
        "hevc", "h265", "hvc1", "hev1" -> "HEVC"
        "av1" -> "AV1"
        "vp9" -> "VP9"
        "mpeg4" -> "MPEG-4"
        "mpeg2video" -> "MPEG-2"
        else -> codec.uppercase()
    }

    fun audioLabel(codec: String?, channels: Int): String? {
        val c = when (codec?.lowercase()?.trim()) {
            null, "" -> null
            "aac" -> "AAC"
            "ac3" -> "Dolby Digital"
            "eac3" -> "Dolby Digital+"
            "truehd" -> "Dolby TrueHD"
            "dts" -> "DTS"
            "mp3" -> "MP3"
            "opus" -> "Opus"
            "flac" -> "FLAC"
            else -> codec.uppercase()
        }
        val ch = when (channels) {
            1 -> "mono"
            2 -> "stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> null
        }
        return listOfNotNull(c, ch).joinToString(" ").ifBlank { null }
    }

    fun bitrateLabel(kbps: Int): String? = when {
        kbps <= 0 -> null
        kbps >= 1000 -> "%.1f Mbps".format(java.util.Locale.US, kbps / 1000f)
        else -> "$kbps kbps"
    }

    /** One short line for comparing versions: "1080p · HEVC · Dolby Digital 5.1 · 6.2 Mbps". */
    fun qualityLine(width: Int, height: Int, videoCodec: String?, audioCodec: String?, channels: Int, kbps: Int): String? =
        listOfNotNull(resolutionLabel(width, height), videoCodecLabel(videoCodec), audioLabel(audioCodec, channels), bitrateLabel(kbps))
            .joinToString(" · ")
            .ifBlank { null }

    /** How the sound sits against the picture, for the sound timing setting. */
    fun audioOffsetLabel(ms: Int): String {
        if (ms == 0) return "In sync"
        val v = kotlin.math.abs(ms)
        val secs = when {
            v % 1000 == 0 -> (v / 1000).toString()
            v % 100 == 0 -> "%.1f".format(java.util.Locale.US, v / 1000f)
            else -> "%.2f".format(java.util.Locale.US, v / 1000f)
        }
        return if (ms < 0) "Sound $secs s earlier" else "Sound $secs s later"
    }
}
