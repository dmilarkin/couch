package app.couch.tv.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import app.couch.tv.data.Category
import app.couch.tv.data.Filter
import app.couch.tv.data.Item
import app.couch.tv.data.PlayRequest
import app.couch.tv.data.Row
import app.couch.tv.data.SearchResult

enum class Tab(val label: String) {
    Home("Home"),
    Movies("Movies"),
    Series("Series"),
    Live("Live TV"),
    Discover("Discover"),
    Search("Search"),
    Settings("Settings"),
}

sealed interface Screen {
    data object Main : Screen
    data class Movie(val id: String) : Screen
    data class Show(val id: String) : Screen
    data class Player(val req: PlayRequest) : Screen
    data object LibraryFilter : Screen
    /** A streaming service or genre page, by Discover source id. */
}

/** A tiny back stack plus the bits of UI state worth keeping when you come back to a screen. */
/** The app's navigation, for the few deep components (poster cards) that need it. */
val LocalNav = staticCompositionLocalOf<Nav?> { null }

class Nav {
    val stack = mutableStateListOf<Screen>(Screen.Main)
    var tab by mutableStateOf(Tab.Home)

    /** The Settings category last open. */
    var settingsCat: String = "Updates"

    /** Settings is showing the big phone QR code, so the corner one steps aside. */
    var bigQrShown by mutableStateOf(false)

    /** Hold OK on a poster: the title the quick menu is open for. */
    var titleMenu by mutableStateOf<Item?>(null)

    /** A short message at the bottom of the screen ("Added to Plan to Watch"). */
    var notice by mutableStateOf<String?>(null)
    var noticeSerial by mutableStateOf(0)
        private set

    fun notify(text: String) {
        notice = text
        noticeSerial++
    }

    val top: Screen get() = stack.last()

    fun push(s: Screen) {
        stack.add(s)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Back to the main screen (Home and the other tabs), closing everything on top. */
    fun popToMain() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun open(itemId: String) {
        when {
            itemId.startsWith("movie:") -> push(Screen.Movie(itemId))
            itemId.startsWith("series:") -> push(Screen.Show(itemId))
        }
    }

    /** Swap the current screen for another (e.g. another version of the same series). */
    fun replaceTop(s: Screen) {
        stack[stack.lastIndex] = s
    }

    fun play(req: PlayRequest) {
        if (top is Screen.Player) stack[stack.lastIndex] = Screen.Player(req) else push(Screen.Player(req))
    }

    // Remembered UI state
    var homeRows: List<Row>? = null
    val listStates = HashMap<String, LazyListState>()
    val gridStates = HashMap<String, LazyGridState>()
    val focusMemory = HashMap<String, String>()
    val filters = HashMap<String, Filter>()
    var liveCategory: String? = null
    /** Live tab shows the TV guide grid instead of the channel list. */
    var liveGuide: Boolean = false

    /** Hours the guide is moved from now. */
    var guideShift: Int = 0

    /** Actor and director rows for the last search. */
    var lastPeople: Pair<String, List<app.couch.tv.data.Row>>? = null

    /** Opens Search with a name (from a cast list), showing that person's films in your library. */
    fun searchFor(name: String) {
        lastQuery = name
        lastResults = null
        lastPeople = null
        focusMemory.remove("search")
        popToMain()
        tab = Tab.Search
    }

    var lastQuery: String = ""

    /** What each Browse tab had loaded, so coming back from a title doesn't start over at the top. */
    class BrowseCache(val filter: Filter, val items: List<Item>, val endReached: Boolean, val syncAt: Long)
    val browseCache = HashMap<String, BrowseCache>()
    var liveCats: List<Category>? = null
    var liveChannels: Pair<String, List<Item>>? = null
    var lastResults: Pair<String, SearchResult>? = null
    /** Last loaded details page per title (MovieDetails or SeriesDetails), shown instantly on return. */
    val details = HashMap<String, Any>()
    val seasonMemory = HashMap<String, Int>()
    var homeDiscover: List<Row>? = null
    var discoverRows: List<Row>? = null

    fun list(key: String): LazyListState = listStates.getOrPut(key) { LazyListState() }
    fun grid(key: String): LazyGridState = gridStates.getOrPut(key) { LazyGridState() }
}
