package app.couch.tv.data

/**
 * Small text helpers with no Android in them, so they can be checked by the unit tests that run
 * on GitHub before each build is published.
 */
object TextTools {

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
}
