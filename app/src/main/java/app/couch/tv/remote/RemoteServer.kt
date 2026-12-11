package app.couch.tv.remote

import app.couch.tv.data.TextTools
import app.couch.tv.BuildConfig
import app.couch.tv.CouchApp
import app.couch.tv.data.HomeLayout
import app.couch.tv.data.Config
import app.couch.tv.CrashLog
import app.couch.tv.data.Card
import app.couch.tv.data.Category
import app.couch.tv.data.Creds
import app.couch.tv.data.Filter
import app.couch.tv.data.Item
import app.couch.tv.data.Repo
import app.couch.tv.data.Sort
import app.couch.tv.data.Xtream
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import app.couch.tv.data.KeepAlive
import app.couch.tv.data.ArtService

/**
 * Tiny web server running on the TV. Your iPhone opens it (via the QR code) for setup,
 * browsing, "Play on TV" and remote control. Everything stays on your home network.
 */
class RemoteServer(private val app: CouchApp, port: Int) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response = try {
        route(session)
    } catch (e: Throwable) {
        json(JSONObject().put("error", e.message ?: e.javaClass.simpleName), Response.Status.INTERNAL_ERROR)
    }

    private fun route(s: IHTTPSession): Response {
        val uri = s.uri ?: "/"
        if (!uri.startsWith("/api/")) return page()

        val token = s.headers["x-couch-token"] ?: s.parameters["t"]?.firstOrNull()
        if (app.prefs.config.value.requirePairing && token != app.prefs.remoteToken) {
            return json(JSONObject().put("error", "This phone isn't paired. Scan the QR code on the TV again."), Response.Status.UNAUTHORIZED)
        }
        val body: JSONObject = if (s.method == Method.POST) {
            val text = readBody(s)
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } else {
            JSONObject()
        }
        fun q(name: String): String? = s.parameters[name]?.firstOrNull()?.takeIf { it.isNotBlank() }

        return when (uri) {
            "/api/state" -> json(state())
            "/api/setup" -> setup(body)
            "/api/settings" -> settings(body)
            "/api/home" -> json(home())
            "/api/browse" -> json(browse(q("kind") ?: "movie", q("cat"), q("lang"), q("decade")?.toIntOrNull(), q("genre"), q("sort"), q("offset")?.toIntOrNull() ?: 0, q("hideWatched") == "1"))
            "/api/watched" -> json(watched(body))
            "/api/options" -> json(options(q("kind") ?: "movie"))
            "/api/search" -> json(search(q("q") ?: ""))
            "/api/people" -> json(people(q("q") ?: ""))
            "/api/recent" -> json(recent(body))
            "/api/item" -> json(item(q("id") ?: ""))
            "/api/quality" -> json(quality(q("ids") ?: ""))
            "/api/play" -> play(body)
            "/api/channel" -> channel(body)
            "/api/profiles" -> profiles(body)
            "/api/backup.json" -> backupFile()
            "/api/restore" -> restore(body)
            "/api/surprise" -> json(surprise(q("kind") ?: "movie"))
            "/api/home/layout" -> json(homeLayout(body))
            "/api/control" -> control(body)
            "/api/favorite" -> json(JSONObject().put("favorite", runBlocking { app.repo.toggleFavorite(body.optString("id")) }))
            "/api/plan" -> json(JSONObject().put("planned", runBlocking { app.repo.togglePlanned(body.optString("id")) }))
            "/api/discover" -> json(discover(q("id")))
            "/api/continue/remove" -> json(continueRemove(body))
            "/api/sync" -> {
                app.sync.start()
                json(JSONObject().put("ok", true))
            }
            "/api/filter" -> if (s.method == Method.POST) setFilter(body) else json(filter())
            "/api/diagnostics" -> {
                if (s.method == Method.POST) CrashLog.clear()
                // Opening the report on the phone counts as having seen it.
                if (q("seen") != null) CrashLog.markSeen()
                json(
                    JSONObject()
                        .put("crash", CrashLog.crash() ?: JSONObject.NULL)
                        .put("error", CrashLog.lastError() ?: JSONObject.NULL)
                        .put("report", CrashLog.fullReport(app)),
                )
            }
            // The whole report as a plain text page, easy to share from the phone's browser.
            "/api/report.txt" -> {
                CrashLog.markSeen()
                val r = NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", CrashLog.fullReport(app))
                r.addHeader("Cache-Control", "no-store")
                r
            }
            "/api/update" -> {
                if (body.optString("action") == "install") app.updater.install() else app.updater.check()
                json(JSONObject().put("ok", true).put("update", updateJson()))
            }
            else -> json(JSONObject().put("error", "Not found"), Response.Status.NOT_FOUND)
        }
    }

    // ------------------------------------------------------------------ plumbing

    private fun readBody(s: IHTTPSession): String {
        val len = s.headers["content-length"]?.toIntOrNull() ?: 0
        if (len <= 0) return ""
        val buf = ByteArray(len)
        var read = 0
        val input = s.inputStream
        while (read < len) {
            val r = input.read(buf, read, len - read)
            if (r < 0) break
            read += r
        }
        return String(buf, 0, read, Charsets.UTF_8)
    }

    private fun json(o: Any, status: Response.Status = Response.Status.OK): Response {
        val r = NanoHTTPD.newFixedLengthResponse(status, "application/json; charset=utf-8", o.toString())
        r.addHeader("Cache-Control", "no-store")
        return r
    }

    private fun page(): Response {
        val html = app.assets.open("web/index.html").use { it.readBytes().toString(Charsets.UTF_8) }
        val r = NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
        r.addHeader("Cache-Control", "no-store")
        return r
    }

    private fun err(msg: String) = JSONObject().put("error", msg)

    private fun itemJson(i: Item): JSONObject = JSONObject()
        .put("id", i.id)
        .put("kind", i.kind)
        .put("title", i.title)
        .put("year", i.year)
        .put("poster", app.art.peek(i)?.poster ?: ArtService.sharpen(i.poster) ?: JSONObject.NULL)
        .put("watched", app.repo.isWatched(i))
        .put("backdrop", i.backdrop ?: JSONObject.NULL)
        .put("rating", TextTools.believableRating(i.rating))
        .put("lang", i.lang ?: JSONObject.NULL)
        .put("quality", i.quality ?: JSONObject.NULL)
        .put("genre", i.genre?.trim(',')?.replace(",", ", ") ?: JSONObject.NULL)
        .put("plot", i.plot ?: JSONObject.NULL)

    private fun cardJson(c: Card): JSONObject = JSONObject()
        .put("id", c.id)
        .put("title", c.title)
        .put("subtitle", c.subtitle ?: JSONObject.NULL)
        .put("image", c.image ?: JSONObject.NULL)
        .put("wide", c.wide)
        .put("progress", c.progress?.toDouble() ?: JSONObject.NULL)
        .put("episodeId", c.resume?.episodeId ?: JSONObject.NULL)
        .put("resume", c.resume != null)
        .put("year", c.item?.year ?: 0)
        .put("lang", c.item?.lang ?: JSONObject.NULL)
        .put("watched", c.item?.let { app.repo.isWatched(it) } ?: false)
        .put("badge", c.badge ?: JSONObject.NULL)

    private fun arr(list: List<JSONObject>) = JSONArray().also { a -> list.forEach { a.put(it) } }

    // ------------------------------------------------------------------ endpoints

    private fun updateJson(): JSONObject {
        val u = app.updater.state.value
        return JSONObject()
            .put("phase", u.phase.name)
            .put("current", app.updater.current)
            .put("latest", u.latest)
            .put("percent", u.percent)
            .put("summary", app.updater.summary(u))
    }

    private fun state(): JSONObject {
        val cfg = app.prefs.config.value
        val sync = app.sync.state.value
        val acct = app.prefs.account
        val np = app.nowPlaying.value
        val counts = runBlocking {
            JSONObject()
                .put("movie", app.db.items().visibleCount("movie"))
                .put("series", app.db.items().visibleCount("series"))
                .put("live", app.db.items().visibleCount("live"))
        }
        return JSONObject()
            .put("configured", cfg.isConfigured)
            .put("server", cfg.server)
            .put("username", cfg.username)
            .put("account", acct?.toJson() ?: JSONObject.NULL)
            .put("tvActive", app.inForeground)
            .put(
                "sync",
                JSONObject()
                    .put("running", sync.running)
                    .put("stage", sync.stage)
                    .put("detail", sync.detail)
                    .put("percent", sync.percent)
                    .put("movies", sync.movies)
                    .put("series", sync.series)
                    .put("live", sync.live)
                    .put("error", sync.error ?: JSONObject.NULL)
                    .put("warning", sync.warning ?: JSONObject.NULL)
                    .put("lastSync", app.prefs.lastSync),
            )
            .put("counts", counts)
            .put(
                "settings",
                JSONObject()
                    .put("tmdb", cfg.tmdbKey.isNotBlank())
                    .put("omdb", cfg.omdbKey.isNotBlank())
                    .put("os", cfg.osKey.isNotBlank())
                    .put("osUser", cfg.osUser)
                    .put("subLang", cfg.subLang)
                    .put("prefLang", cfg.prefLang)
                    .put("userAgent", cfg.userAgent)
                    .put("liveFormat", cfg.liveFormat)
                    .put("autoplayNext", cfg.autoplayNext)
                    .put("previews", cfg.previews)
                    .put("hideWatched", cfg.hideWatched)
                    .put("matchFrameRate", cfg.matchFrameRate)
                    .put("subSize", cfg.subSize)
                    .put("audioOffsetMs", cfg.audioOffsetMs)
                    .put("subBox", cfg.subBox)
                    .put("autoSubs", cfg.autoSubs)
                    .put("showAdult", cfg.showAdult)
                    .put("filterChosen", cfg.filterChosen)
                    .put("discover", app.discover.enabled)
                    .put("keyCheck", app.prefs.keyCheck)
                    .put("keyCheckAt", app.prefs.keyCheckAt),
            )
            .put("crashUnseen", CrashLog.hasUnseen())
            .put("update", updateJson())
            .put("tv", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim())
            .put("version", BuildConfig.VERSION_NAME)
            .put(
                "nowPlaying",
                if (np == null) {
                    JSONObject.NULL
                } else {
                    JSONObject()
                        .put("title", np.title)
                        .put("subtitle", np.subtitle ?: JSONObject.NULL)
                        .put("image", np.image ?: JSONObject.NULL)
                        .put("kind", np.kind)
                        .put("positionMs", np.positionMs)
                        .put("durationMs", np.durationMs)
                        .put("playing", np.playing)
                        .put("speed", np.speed.toDouble())
                        .put("hasNext", np.hasNext)
                        .put(
                            "subtitles",
                            arr(np.subtitles.map { JSONObject().put("index", it.index).put("label", it.label).put("selected", it.selected) }),
                        )
                        .put("subOffsetMs", np.subOffsetMs ?: JSONObject.NULL)
                        .put("subSize", cfg.subSize)
                        .put("audioOffsetMs", cfg.audioOffsetMs)
                },
            )
            .put("profiles", profilesJson())
            .put(
                "provider",
                app.provider.status.value.let { p ->
                    JSONObject().put("problem", p.problem ?: JSONObject.NULL).put("expiry", p.expiry ?: JSONObject.NULL)
                },
            )
    }

    private fun profilesJson(): JSONObject {
        val p = app.profiles.state.value
        return JSONObject()
            .put("enabled", p.enabled)
            .put("current", p.current)
            .put("currentName", p.currentProfile?.name ?: JSONObject.NULL)
            .put("list", arr(p.list.map { JSONObject().put("id", it.id).put("name", it.name) }))
    }

    /** Profiles from the phone: {action: enable | disable | add | rename | remove | switch, id, name}. */
    private fun profiles(b: JSONObject): Response {
        val id = b.optString("id")
        val name = b.optString("name")
        when (b.optString("action")) {
            "enable" -> app.profiles.setEnabled(true)
            "disable" -> app.profiles.setEnabled(false)
            "add" -> app.profiles.add(name)
            "rename" -> app.profiles.rename(id, name)
            "remove" -> if (!app.profiles.remove(id)) return json(err("Switch to another profile before removing this one"))
            "switch" -> runBlocking { app.profiles.switchTo(id) }
        }
        return json(JSONObject().put("ok", true).put("profiles", profilesJson()))
    }

    private fun backupFile(): Response {
        val text = runBlocking { app.backup.full() }.toString()
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        val r = NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", text)
        r.addHeader("Content-Disposition", "attachment; filename=\"couch-backup-$day.json\"")
        r.addHeader("Cache-Control", "no-store")
        return r
    }

    private fun restore(b: JSONObject): Response {
        val summary = try {
            runBlocking { app.backup.restore(b) }
        } catch (e: Exception) {
            return json(err(e.message ?: "Couldn't restore that file"))
        }
        return json(JSONObject().put("ok", true).put("note", summary))
    }

    private fun setup(b: JSONObject): Response {
        val creds = Creds.from(b.optString("server"), b.optString("username"), b.optString("password"), b.optString("m3u"))
            ?: return json(err("Enter the server, username and password, or paste your M3U link."))
        val account = try {
            Xtream(app.http, creds).login()
        } catch (e: Exception) {
            return json(err(e.message ?: "Couldn't reach the server"))
        }
        app.signIn(creds, account)
        return json(JSONObject().put("ok", true).put("account", account.toJson()))
    }

    private fun settings(b: JSONObject): Response {
        fun str(k: String): String? = if (b.has(k) && !b.isNull(k)) b.optString(k).trim() else null
        fun bool(k: String): Boolean? = if (b.has(k) && !b.isNull(k)) b.optBoolean(k) else null
        val adultBefore = app.prefs.config.value.showAdult
        app.prefs.update { c ->
            c.copy(
                tmdbKey = str("tmdbKey") ?: c.tmdbKey,
                omdbKey = str("omdbKey") ?: c.omdbKey,
                osKey = str("osKey") ?: c.osKey,
                osUser = str("osUser") ?: c.osUser,
                osPass = str("osPass") ?: c.osPass,
                subLang = str("subLang")?.takeIf { it.isNotEmpty() } ?: c.subLang,
                prefLang = str("prefLang")?.takeIf { it.isNotEmpty() } ?: c.prefLang,
                userAgent = str("userAgent")?.takeIf { it.isNotEmpty() } ?: c.userAgent,
                liveFormat = str("liveFormat")?.takeIf { it == "ts" || it == "m3u8" } ?: c.liveFormat,
                autoplayNext = bool("autoplayNext") ?: c.autoplayNext,
                showAdult = bool("showAdult") ?: c.showAdult,
                previews = bool("previews") ?: c.previews,
                hideWatched = bool("hideWatched") ?: c.hideWatched,
                matchFrameRate = bool("matchFrameRate") ?: c.matchFrameRate,
                subSize = if (b.has("subSize")) b.optInt("subSize", c.subSize).coerceIn(0, 3) else c.subSize,
                audioOffsetMs = if (b.has("audioOffsetMs")) {
                    b.optInt("audioOffsetMs", c.audioOffsetMs).coerceIn(-Config.AUDIO_OFFSET_MAX, Config.AUDIO_OFFSET_MAX)
                } else {
                    c.audioOffsetMs
                },
                subBox = bool("subBox") ?: c.subBox,
                autoSubs = bool("autoSubs") ?: c.autoSubs,
            )
        }
        if (b.has("osUser") || b.has("osPass")) app.prefs.osToken = null
        // Check new keys right away so the phone can show whether they work.
        if (listOf("tmdbKey", "omdbKey", "osKey", "osUser", "osPass").any { b.has(it) }) KeepAlive.run(app, force = true)
        if (adultBefore != app.prefs.config.value.showAdult) app.sync.start()
        return json(JSONObject().put("ok", true).put("state", state()))
    }

    /** Picture and sound details for versions of a title, so the phone can show them next to each one. */
    private fun quality(ids: String): JSONObject = runBlocking {
        val map = app.repo.versionQualities(ids.split(',').map { it.trim() }.filter { it.isNotEmpty() })
        JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }
    }

    private fun home(): JSONObject = runBlocking {
        val discover = try {
            app.discover.homeRows()
        } catch (e: Exception) {
            emptyList()
        }
        val rows = Repo.mergeHome(app.repo.homeRows(), discover, app.prefs.config.value)
        JSONObject().put(
            "rows",
            arr(rows.map { r -> JSONObject().put("key", r.key).put("title", r.title).put("wide", r.wide).put("cards", arr(r.cards.map(::cardJson))) }),
        )
    }

    private fun browse(kind: String, cat: String?, lang: String?, decade: Int?, genre: String?, sort: String?, offset: Int, hideWatched: Boolean): JSONObject = runBlocking {
        val f = Filter(
            kind = kind,
            categoryId = cat,
            lang = lang,
            decade = decade,
            genre = genre,
            sort = Sort.entries.firstOrNull { it.name == sort } ?: Sort.Recent,
            hideWatched = hideWatched,
        )
        val list = app.repo.browse(f, offset, 60)
        JSONObject().put("items", arr(list.map(::itemJson))).put("more", list.size == 60)
    }

    /** Mark a movie or series (every episode) as watched or not; or some episodes when "episodes" is given. */
    private fun watched(body: JSONObject): JSONObject = runBlocking {
        val id = body.optString("id")
        if (id.isBlank()) return@runBlocking err("Missing id")
        val on = body.optBoolean("watched", true)
        val eps = body.optJSONArray("episodes")
        if (eps != null && eps.length() > 0) {
            app.repo.setEpisodesWatched(id, (0 until eps.length()).map { eps.optString(it) }, on)
        } else {
            app.repo.setWatched(id, on)
        }
        app.bus.refreshHome()
        JSONObject().put("ok", true)
    }

    private fun options(kind: String): JSONObject = runBlocking {
        val o = app.repo.browseOptions(kind)
        JSONObject()
            .put("categories", arr(o.categories.map { JSONObject().put("id", it.id).put("name", it.name) }))
            .put("langs", JSONArray(o.langs))
            .put("decades", JSONArray(o.decades))
            .put("genres", JSONArray(o.genres))
            .put("sorts", arr(Sort.entries.map { JSONObject().put("id", it.name).put("label", it.label) }))
    }

    private fun search(q: String): JSONObject = runBlocking {
        val r = app.repo.search(q, 30)
        JSONObject()
            .put("movies", arr(r.movies.map(::itemJson)))
            .put("series", arr(r.series.map(::itemJson)))
            .put("live", arr(r.live.map(::itemJson)))
            .put("close", arr(r.close.map(::itemJson)))
    }

    /** Recent searches: GET lists them; {q} adds one; {clear: true} empties the list. */
    private fun recent(b: JSONObject): JSONObject {
        when {
            b.optBoolean("clear", false) -> app.prefs.clearRecentSearches()
            b.optString("q").isNotBlank() -> app.prefs.addRecentSearch(b.optString("q"))
        }
        return JSONObject().put("ok", true).put("recent", JSONArray(app.prefs.recentSearches))
    }

    /** Actor and director rows for a search, like the TV's. Says why when it can't. */
    private fun people(q: String): JSONObject = runBlocking {
        val out = JSONObject()
        if (!app.discover.enabled) return@runBlocking out.put("rows", JSONArray()).put("note", "Searching by actor or director needs a free TMDB key (Settings).")
        try {
            val rows = app.discover.people(q)
            out.put("rows", arr(rows.map { r -> JSONObject().put("title", r.title).put("cards", arr(r.cards.map(::cardJson))) }))
        } catch (e: Exception) {
            out.put("rows", JSONArray()).put("note", "Couldn't search actors and directors: ${e.message ?: "TMDB didn't answer"}")
        }
    }

    private fun item(id: String): JSONObject = runBlocking {
        when {
            id.startsWith("movie:") -> {
                val d = app.repo.movieDetails(id) ?: return@runBlocking err("Not found")
                JSONObject()
                    .put("item", itemJson(d.item))
                    .put("versions", arr(d.versions.map { JSONObject().put("id", it.id).put("label", app.repo.versionLabel(it)) }))
                    .put("plot", d.meta?.overview ?: d.info?.plot ?: d.item.plot ?: JSONObject.NULL)
                    .put("backdrop", d.meta?.backdrop ?: d.info?.backdrop ?: d.item.backdrop ?: JSONObject.NULL)
                    .put("cast", d.info?.cast ?: d.meta?.cast ?: JSONObject.NULL)
                    .put("director", d.info?.director ?: JSONObject.NULL)
                    .put("genre", d.info?.genre ?: d.meta?.genres?.joinToString(", ") ?: JSONObject.NULL)
                    .put("runtimeMin", (d.info?.durationSecs ?: 0).let { if (it > 0) it / 60 else d.meta?.runtimeMin ?: 0 })
                    .put("meta", d.meta?.toJson() ?: JSONObject.NULL)
                    .put("favorite", d.favorite)
                    .put("planned", d.planned)
                    .put("watched", app.repo.isWatched(d.item))
                    .put("logo", app.art.peek(d.item)?.logo ?: JSONObject.NULL)
                    .put(
                        "progress",
                        d.progress?.let { p ->
                            JSONObject().put("positionMs", p.positionMs).put("durationMs", p.durationMs).put("finished", p.finished)
                        } ?: JSONObject.NULL,
                    )
            }
            id.startsWith("series:") -> {
                val d = app.repo.seriesDetails(id) ?: return@runBlocking err("Not found")
                JSONObject()
                    .put("item", itemJson(d.item))
                    .put("plot", d.meta?.overview ?: d.info.plot ?: d.item.plot ?: JSONObject.NULL)
                    .put("backdrop", d.meta?.backdrop ?: d.info.backdrop ?: d.item.backdrop ?: JSONObject.NULL)
                    .put("cast", d.info.cast ?: d.meta?.cast ?: JSONObject.NULL)
                    .put("genre", d.info.genre ?: JSONObject.NULL)
                    .put("meta", d.meta?.toJson() ?: JSONObject.NULL)
                    .put("favorite", d.favorite)
                    .put("planned", d.planned)
                    .put("watched", app.repo.isWatched(d.item))
                    .put("logo", app.art.peek(d.item)?.logo ?: JSONObject.NULL)
                    .put("versions", arr(d.versions.map { JSONObject().put("id", it.id).put("label", app.repo.versionLabel(it)) }))
                    .put(
                        "resume",
                        d.resume?.let { JSONObject().put("episodeId", it.episode.id).put("label", it.label).put("positionMs", it.positionMs) }
                            ?: JSONObject.NULL,
                    )
                    .put(
                        "seasons",
                        arr(
                            d.info.seasons.map { s ->
                                JSONObject()
                                    .put("number", s.number)
                                    .put("name", s.name)
                                    .put(
                                        "episodes",
                                        arr(
                                            s.episodes.map { e ->
                                                val p = d.progress[e.id]
                                                JSONObject()
                                                    .put("id", e.id)
                                                    .put("number", e.number)
                                                    .put("title", e.title)
                                                    .put("plot", e.plot ?: JSONObject.NULL)
                                                    .put("image", e.image ?: JSONObject.NULL)
                                                    .put("durationSecs", e.durationSecs)
                                                    .put("positionMs", p?.positionMs ?: 0L)
                                                    .put("finished", p?.finished == true)
                                            },
                                        ),
                                    )
                            },
                        ),
                    )
            }
            id.startsWith("live:") -> {
                val i = app.db.items().get(id) ?: return@runBlocking err("Not found")
                JSONObject().put("item", itemJson(i))
            }
            else -> err("Not found")
        }
    }

    private fun play(b: JSONObject): Response {
        val id = b.optString("id")
        val ep = b.optString("episodeId").takeIf { it.isNotBlank() && it != "null" }
        val version = b.optString("versionId").takeIf { it.isNotBlank() && it != "null" }
        val fromStart = b.optBoolean("fromStart", false)
        val req = runBlocking { app.repo.playAny(id, ep, fromStart, version) }
            ?: return json(err("Couldn't find that title"))
        val delivered = app.requestPlay(req)
        return json(
            JSONObject().put("ok", true).put("delivered", delivered).put(
                "note",
                if (delivered) "Playing on your TV" else "Open Couch on the TV and it will start playing",
            ),
        )
    }

    /** Surprise me: a random well-rated title you haven't seen. */
    private fun surprise(kind: String): JSONObject = runBlocking {
        val pick = app.repo.surprise(kind) ?: return@runBlocking err("Nothing left to suggest: you've seen it all")
        JSONObject().put("ok", true).put("id", pick.id).put("title", pick.title)
    }

    /**
     * Home rows: GET-style (empty body) lists them; {id, show} switches one on or off;
     * {id, move: -1 | 1} moves it; {reset: true} goes back to the usual order.
     */
    private fun homeLayout(b: JSONObject): JSONObject {
        val id = b.optString("id").takeIf { it.isNotBlank() }
        when {
            b.optBoolean("reset", false) -> app.prefs.update { it.copy(homeOrder = emptyList(), homeHidden = emptySet()) }
            id != null && b.has("show") -> app.prefs.update { c ->
                c.copy(homeHidden = if (b.optBoolean("show")) c.homeHidden - id else c.homeHidden + id)
            }
            id != null && b.has("move") -> app.prefs.update { HomeLayout.move(it, id, b.optInt("move")) }
        }
        val cfg = app.prefs.config.value
        val arr = JSONArray()
        HomeLayout.ordered(cfg).forEach { g -> arr.put(JSONObject().put("id", g.id).put("label", g.label).put("shown", g.id !in cfg.homeHidden)) }
        return JSONObject().put("ok", true).put("rows", arr).put("custom", cfg.homeOrder.isNotEmpty() || cfg.homeHidden.isNotEmpty())
    }

    /** Tunes to a channel by its number: a quick change if live TV is already on, otherwise starts it. */
    private fun channel(b: JSONObject): Response {
        val num = b.optInt("num", 0)
        if (num <= 0) return json(err("Type a channel number"))
        val np = app.nowPlaying.value
        if (np != null && (np.kind == "live" || np.kind == "catchup")) {
            app.bus.send(RemoteCommand.Control("channel", num.toDouble()))
            return json(JSONObject().put("ok", true).put("note", "Changing to channel $num"))
        }
        val req = runBlocking { app.repo.liveByNumber(num) } ?: return json(err("No channel $num"))
        val delivered = app.requestPlay(req)
        return json(JSONObject().put("ok", true).put("note", if (delivered) "Playing ${req.title}" else "Open Couch on the TV and it will start playing"))
    }

    private fun control(b: JSONObject): Response {
        if (app.nowPlaying.value == null) return json(err("Nothing is playing on the TV right now"))
        app.bus.send(RemoteCommand.Control(b.optString("cmd"), b.optDouble("value", 0.0)))
        return json(JSONObject().put("ok", true))
    }

    /** Without an id: the list of Discover rows. With an id: that row, matched to the library. */
    private fun discover(id: String?): JSONObject = runBlocking {
        if (id == null) {
            JSONObject()
                .put("enabled", app.discover.enabled)
                .put("shelves", arr(app.discover.activeShelves().map { JSONObject().put("id", it.id).put("title", it.title) }))
        } else {
            val shelf = app.discover.shelf(id)
            val row = shelf?.let {
                try {
                    app.discover.row(it)
                } catch (e: Exception) {
                    null
                }
            }
            JSONObject().put(
                "row",
                if (row == null) JSONObject.NULL else JSONObject().put("key", row.key).put("title", row.title).put("cards", arr(row.cards.map(::cardJson))),
            )
        }
    }

    /** Takes a title off Continue Watching (it comes back if you watch it again). */
    private fun continueRemove(body: JSONObject): JSONObject = runBlocking {
        val id = body.optString("id")
        if (id.isBlank()) return@runBlocking err("Missing id")
        app.repo.dismissContinue(id)
        app.bus.refreshHome()
        JSONObject().put("ok", true)
    }

    private fun filter(): JSONObject = runBlocking {
        val cfg = app.prefs.config.value
        val o = app.repo.filterOptions()
        fun catJson(kind: String, list: List<Pair<Category, Int>>) = arr(
            list.map { (c, n) ->
                JSONObject().put("id", c.id).put("name", c.name).put("count", n).put("lang", c.lang ?: JSONObject.NULL)
                    .put("hidden", cfg.hiddenCats.contains("$kind:${c.id}"))
            },
        )
        JSONObject()
            .put(
                "langs",
                arr(o.langs.map { (l, n) -> JSONObject().put("lang", l).put("count", n).put("hidden", cfg.hiddenLangs.contains(l)) }),
            )
            .put(
                "categories",
                JSONObject()
                    .put("movie", catJson("movie", o.categories["movie"].orEmpty()))
                    .put("series", catJson("series", o.categories["series"].orEmpty()))
                    .put("live", catJson("live", o.categories["live"].orEmpty())),
            )
            .put("syncing", app.sync.state.value.running)
            .put("filterChosen", cfg.filterChosen)
    }

    private fun setFilter(b: JSONObject): Response {
        fun set(k: String): Set<String> {
            val a = b.optJSONArray(k) ?: return emptySet()
            return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet()
        }
        runBlocking { app.repo.setFilter(set("hiddenLangs"), set("hiddenCats")) }
        return json(JSONObject().put("ok", true))
    }
}
