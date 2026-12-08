package app.couch.tv.data

/**
 * Home screen control. Rows change from day to day (genres, decades, Discover picks), so the
 * order and the switches work on kinds of row: "Genres" covers every genre row, for example.
 */
object HomeLayout {

    data class Group(val id: String, val label: String)

    /** Every kind of Home row, in the usual order. */
    val GROUPS = listOf(
        Group("cw", "Continue Watching"),
        Group("plan", "Plan to Watch"),
        Group("fav", "My List"),
        Group("fresh", "Fresh arrivals worth watching"),
        Group("soon", "Coming soon for your shows"),
        Group("trending", "Trending"),
        Group("byw", "Because you watched"),
        Group("picks", "Discover picks of the day"),
        Group("surprise", "Surprise me"),
        Group("new", "New movies and series"),
        Group("top", "Top rated"),
        Group("lang", "Other languages"),
        Group("decade", "Decades"),
        Group("genre", "Genres"),
        Group("other", "Everything else"),
    )

    fun groupOf(key: String): String = when {
        key == "cw" || key == "plan" || key == "fav" || key == "fresh" || key == "soon" || key == "surprise" -> key
        key.startsWith("disc-trending") -> "trending"
        key.startsWith("disc-byw") -> "byw"
        key.startsWith("disc-") -> "picks"
        key == "new-movies" || key == "new-series" -> "new"
        key.startsWith("top-") -> "top"
        key.startsWith("lang-") -> "lang"
        key.startsWith("decade-") -> "decade"
        key.startsWith("genre-") -> "genre"
        else -> "other"
    }

    /** The kinds of row in your order: the ones you arranged first, the rest as usual. */
    fun ordered(cfg: Config): List<Group> {
        val known = GROUPS.associateBy { it.id }
        val mine = cfg.homeOrder.mapNotNull { known[it] }
        return mine + GROUPS.filter { it !in mine }
    }

    /** Home rows with your switches and order applied. */
    fun apply(rows: List<Row>, cfg: Config): List<Row> {
        val visible = rows.filter { groupOf(it.key) !in cfg.homeHidden }
        if (cfg.homeOrder.isEmpty()) return visible
        val rank = ordered(cfg).withIndex().associate { (i, g) -> g.id to i }
        return visible.withIndex()
            .sortedWith(compareBy({ rank[groupOf(it.value.key)] ?: Int.MAX_VALUE }, { it.index }))
            .map { it.value }
    }

    /** Moves a kind of row one place up (-1) or down (+1). */
    fun move(cfg: Config, id: String, dir: Int): Config {
        val list = ordered(cfg).map { it.id }.toMutableList()
        val i = list.indexOf(id)
        val j = i + dir
        if (i < 0 || j !in list.indices) return cfg
        list[i] = list[j].also { list[j] = list[i] }
        return cfg.copy(homeOrder = list)
    }
}
