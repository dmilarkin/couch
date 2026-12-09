package app.couch.tv

import android.app.Application
import android.content.Intent
import app.couch.tv.data.Account
import app.couch.tv.data.CatalogSync
import app.couch.tv.data.CouchDb
import app.couch.tv.data.Discover
import app.couch.tv.data.Creds
import app.couch.tv.data.MetaService
import app.couch.tv.data.PlayRequest
import app.couch.tv.data.Prefs
import app.couch.tv.data.Repo
import app.couch.tv.data.SubtitleService
import app.couch.tv.remote.NetUtil
import app.couch.tv.remote.NowPlaying
import app.couch.tv.remote.RemoteBus
import app.couch.tv.remote.RemoteCommand
import app.couch.tv.remote.RemoteServer
import coil.ImageLoader
import coil.ImageLoaderFactory
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import app.couch.tv.data.ArtService
import app.couch.tv.data.Shows
import app.couch.tv.data.Profiles
import app.couch.tv.data.Provider
import app.couch.tv.data.Backup

class CouchApp : Application(), ImageLoaderFactory {

    lateinit var prefs: Prefs
        private set
    lateinit var http: OkHttpClient
        private set
    lateinit var db: CouchDb
        private set
    lateinit var repo: Repo
        private set
    lateinit var sync: CatalogSync
        private set
    lateinit var meta: MetaService
        private set
    lateinit var subs: SubtitleService
        private set
    lateinit var discover: Discover
        private set
    val updater by lazy { Updater(this) }
    lateinit var art: ArtService
        private set
    lateinit var shows: Shows
        private set
    lateinit var backup: Backup
        private set
    lateinit var profiles: Profiles
    lateinit var provider: Provider
        private set

    /** When Couch last went to the background, for "Who's watching?". */
    var lastStopAt = 0L

    // Background work: a failure gets written to the problem report instead of closing the app.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> CrashLog.note(e) })
    val bus = RemoteBus()
    val nowPlaying = MutableStateFlow<NowPlaying?>(null)

    var server: RemoteServer? = null
        private set

    @Volatile
    var inForeground = false

    /** When a remote button was last pressed (uptime ms). Background work steps aside while you browse. */
    @Volatile
    var lastInputAt = 0L

    /**
     * Low-priority threads for library refreshes and artwork, so they never compete with the
     * screen for the TV's processor.
     */
    val background: CoroutineDispatcher = Executors.newFixedThreadPool(2) { r ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "couch-background").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    /**
     * Waits while someone is pressing buttons (up to a few seconds at a time), so a library
     * refresh pauses between batches instead of making browsing stutter.
     */
    suspend fun yieldToBrowsing(maxWaitMs: Long = 4_000) {
        var waited = 0L
        while (inForeground && android.os.SystemClock.uptimeMillis() - lastInputAt < 1_500 && waited < maxWaitMs) {
            delay(250)
            waited += 250
        }
    }

    private var refreshSoon: kotlinx.coroutines.Job? = null

    /** Refreshes an old library a little after Couch comes on screen, not while you're finding your way in. */
    fun refreshLibrarySoon() {
        if (refreshSoon?.isActive == true) return
        refreshSoon = scope.launch {
            delay(45_000)
            refreshLibraryIfDue()
        }
    }

    companion object {
        /** For the few places (poster cards) that need the app but aren't handed it. */
        lateinit var instance: CouchApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        prefs = Prefs(this)
        http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request()
                val withUa = if (req.header("User-Agent") == null) {
                    req.newBuilder().header("User-Agent", prefs.config.value.userAgent).build()
                } else {
                    req
                }
                chain.proceed(withUa)
            }
            .build()
        db = CouchDb.create(this)
        repo = Repo(this)
        sync = CatalogSync(this)
        meta = MetaService(this)
        subs = SubtitleService(this)
        discover = Discover(this)
        art = ArtService(this)
        shows = Shows(this)
        backup = Backup(this)
        profiles = Profiles(this)
        provider = Provider(this)
        startServer()
        AutoStart.sync(this)
        scope.launch { repo.refreshWatched() }

        // A new version of the title parser re-reads the library once, so new merging rules apply.
        val outdated = prefs.catalogVersion < CatalogSync.CATALOG_VERSION
        if (prefs.config.value.isConfigured && outdated) sync.start() else refreshLibrarySoon()
        // After each library update, look for new episodes of the series you watch.
        scope.launch {
            var last = sync.state.value.finishedAt
            sync.state.collect { st ->
                if (!st.running && st.finishedAt != last && st.finishedAt > 0) {
                    last = st.finishedAt
                    shows.checkNewEpisodes()
                }
            }
        }
        // Check every half hour, so the library is fresh when you sit down (and quietly overnight).
        scope.launch {
            while (true) {
                delay(30 * 60_000L)
                refreshLibraryIfDue()
            }
        }
    }

    /**
     * Updates the library in the background when it's more than 20 hours old, or overnight
     * (3 to 6 am) when it's more than 10 hours old. Never while something is playing.
     */
    fun refreshLibraryIfDue() {
        if (!prefs.config.value.isConfigured || sync.state.value.running || nowPlaying.value != null) return
        val age = System.currentTimeMillis() - prefs.lastSync
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (age > 20L * 3600_000 || (hour in 3..5 && age > 10L * 3600_000)) {
            CrashLog.note("Library refresh (${age / 3600_000} h old)")
            sync.start()
        }
    }

    private fun startServer() {
        for (port in listOf(8642, 8643, 8644, 8645)) {
            try {
                val s = RemoteServer(this, port)
                s.start(10_000, true)
                server = s
                return
            } catch (e: Exception) {
                // port busy, try the next one
            }
        }
    }

    /** The address the QR code points to, e.g. http://192.168.1.40:8642/?t=abc123 */
    fun remoteUrl(): String? {
        val ip = NetUtil.localIp() ?: return null
        val s = server ?: return null
        return "http://$ip:${s.listeningPort}/?t=${prefs.remoteToken}"
    }

    /**
     * What the small QR code in the corner holds: just the address (short, so it scans from the couch),
     * or the full pairing link when "Phones need the QR code" is on.
     */
    fun quickQrUrl(): String? {
        val host = remoteHost() ?: return null
        return if (prefs.config.value.requirePairing) remoteUrl() else "http://$host/"
    }

    fun remoteHost(): String? {
        val ip = NetUtil.localIp() ?: return null
        val s = server ?: return null
        return "$ip:${s.listeningPort}"
    }

    fun signIn(creds: Creds, account: Account) {
        val changedServer = prefs.config.value.server != creds.server || prefs.config.value.username != creds.username
        prefs.update { it.copy(server = creds.server, username = creds.username, password = creds.password) }
        prefs.account = account
        if (changedServer) prefs.lastSync = 0L
        sync.start()
    }

    fun signOut() {
        prefs.signOut()
        scope.launch(Dispatchers.IO) { db.clearAllTables() }
    }

    /** Called by the phone remote. If the TV app is in the background we keep it and try to come to the front. */
    fun requestPlay(req: PlayRequest): Boolean {
        return if (inForeground) {
            bus.send(RemoteCommand.Play(req))
            true
        } else {
            bus.pending = req
            bus.pendingAt = System.currentTimeMillis()
            try {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                // Android may block background launches; it will play when Couch is opened.
            }
            false
        }
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(http)
            .crossfade(true)
            // Posters can eat memory fast on a TV; keep the in-memory cache modest.
            .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.15).build() }
            .build()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        CrashLog.note("Android asked Couch to free memory (level $level). ${CrashLog.memoryLine(this)}")
        // Running low while on screen: drop cached posters first, before Android starts closing apps.
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            try {
                coil.Coil.imageLoader(this).memoryCache?.clear()
            } catch (e: Exception) {
                // ignore
            }
        }
        CrashLog.flush()
    }
}
