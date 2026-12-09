package app.couch.tv

import app.couch.tv.data.Config
import app.couch.tv.data.HomeLayout
import app.couch.tv.data.Row
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLayoutTest {

    private fun rows(vararg keys: String) = keys.map { Row(it, it, emptyList()) }

    @Test
    fun rowsKeepTheirOrderUntilArranged() {
        val r = rows("cw", "disc-trending-movies", "new-movies", "genre-Drama")
        assertEquals(r, HomeLayout.apply(r, Config()))
    }

    @Test
    fun hiddenKindsDisappear() {
        val out = HomeLayout.apply(rows("cw", "genre-Drama", "genre-Comedy", "top-movies"), Config(homeHidden = setOf("genre")))
        assertEquals(listOf("cw", "top-movies"), out.map { it.key })
    }

    @Test
    fun movingAKindMovesAllItsRows() {
        val cfg = HomeLayout.move(HomeLayout.move(Config(), "genre", -1), "genre", -1)
        val order = HomeLayout.ordered(cfg).map { it.id }
        assertEquals(order.indexOf("lang") + 1, order.indexOf("decade"))
        assertEquals(order.indexOf("genre") + 1, order.indexOf("lang"))
        val out = HomeLayout.apply(rows("lang-fr", "decade-1990", "genre-Drama", "genre-Comedy"), cfg)
        assertEquals(listOf("genre-Drama", "genre-Comedy", "lang-fr", "decade-1990"), out.map { it.key })
    }

    @Test
    fun discoverRowsAreGrouped() {
        assertEquals("trending", HomeLayout.groupOf("disc-trending-tv"))
        assertEquals("byw", HomeLayout.groupOf("disc-byw-123"))
        assertEquals("picks", HomeLayout.groupOf("disc-christmas"))
        assertEquals("other", HomeLayout.groupOf("something-new"))
    }
}
