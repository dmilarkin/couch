package app.couch.tv.data

import app.couch.tv.CouchApp
import app.couch.tv.CrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Keeps up with the series you watch: new episodes that reach your library after you'd caught
 * up, and when the next episode airs (from TMDB).
 */
class Shows(private val app: CouchApp) {

    /** Series you've watched in the last four months, most recent first. */
    private suspend fun followed(limit: Int = 30): List<Item> {
        val cutoff = System.currentTimeMillis() - 120L * 24 * 3600_000
        val ids = app.db.progress().recent()
            .filter { (it.kind == "episode" || it.kind == "series") && it.updatedAt > cutoff }
            .map { it.itemId }
            .distinct()
            .take(limit)
        return app.repo.itemsInOrder(ids).filter { it.kind == "series" && !it.hidden }
    }

    /**
     * After a library update: for each series you'd watched to the latest episode, a newly added
     * episode goes to the front of Continue Watching, marked New episode.
     */
    suspend fun checkNewEpisodes() = withContext(Dispatchers.IO) {
        var found = 0
        for (series in followed()) {
            try {
                val info = app.repo.seriesInfo(series.streamId)
                val flat = app.repo.flatEpisodes(info)
                val countKey = "epcount:${series.id}"
                val before = app.db.cache().get(countKey)?.json?.toIntOrNull()
                app.db.cache().put(CacheEntry(countKey, flat.size.toString(), System.currentTimeMillis()))
                if (before == null || flat.size <= before) continue
                val progress = app.db.progress().allFor(series.id).filter { it.episodeId != null }.associateBy { it.episodeId!! }
                val frontier = flat.indexOfLast { progress[it.id]?.finished == true }
                // Only when you'd finished everything that was there before.
                if (frontier < 0 || frontier < before - 1) continue
                val next = flat.getOrNull(frontier + 1) ?: continue
                if (progress[next.id] != null) continue
                val now = System.currentTimeMillis()
                app.db.progress().clearUpNext(series.id)
                app.db.progress().delete("sd:${series.groupKey}")
                app.db.progress().upsert(app.repo.episodeProgress(series, info, next, finished = false, updatedAt = now, upNext = true))
                app.prefs.newEpisodes = app.prefs.newEpisodes + next.id
                found++
            } catch (e: Exception) {
                // One series failing (provider hiccup) shouldn't stop the rest.
            }
        }
        if (found > 0) {
            CrashLog.note("New episodes for $found series")
            app.repo.refreshWatched()
            app.bus.refreshHome()
        }
    }

    /** "Coming soon for your shows": the next episode of each series you watch, when TMDB knows it. */
    suspend fun comingSoon(): Row? = withContext(Dispatchers.IO) {
        if (!app.discover.enabled) return@withContext null
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val upcoming = ArrayList<Pair<Long, Card>>()
        for (series in followed(20)) {
            val next = nextEpisode(series) ?: continue
            val date = try {
                iso.parse(next.optString("air_date"))?.time
            } catch (e: Exception) {
                null
            } ?: continue
            if (date < today || date > today + 45L * 24 * 3600_000) continue
            val label = "S${next.optInt("season_number")} E${next.optInt("episode_number")} · ${dayLabel(date, today)}"
            val art = app.art.peek(series)
            upcoming += date to Card(
                id = series.id,
                title = series.title,
                subtitle = label,
                image = art?.backdrop ?: series.backdrop ?: series.poster,
                wide = true,
                item = series,
            )
        }
        if (upcoming.isEmpty()) null else Row("soon", "Coming soon for your shows", upcoming.sortedBy { it.first }.map { it.second }, wide = true)
    }

    /** TMDB's next_episode_to_air for a series, cached for 12 hours. */
    private suspend fun nextEpisode(series: Item): JSONObject? {
        val cacheId = "nextep:${series.id}"
        app.db.cache().get(cacheId)?.let { c ->
            if (System.currentTimeMillis() - c.savedAt < 12L * 3600_000) {
                return if (c.json == "{}") null else JSONObject(c.json)
            }
        }
        val tmdbId = series.tmdbId?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: app.meta.findTmdbId("tv", series.title, series.year)
        val next = if (tmdbId == null) null else (app.meta.tmdb("tv/$tmdbId") ?: return null).optJSONObject("next_episode_to_air")
        app.db.cache().put(CacheEntry(cacheId, next?.toString() ?: "{}", System.currentTimeMillis()))
        return next
    }

    private fun dayLabel(date: Long, today: Long): String {
        val days = ((date - today) / (24 * 3600_000L)).toInt()
        return when (days) {
            0 -> "Today"
            1 -> "Tomorrow"
            in 2..6 -> SimpleDateFormat("EEEE", Locale.getDefault()).format(date)
            else -> SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(date)
        }
    }
}
