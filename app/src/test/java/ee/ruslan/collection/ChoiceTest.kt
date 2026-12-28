package ee.ruslan.collection

import org.junit.Assert.assertEquals
import org.junit.Test

class ChoiceTest {
    private val film = listOf(Mark(0, "ru", "DUB", "dts 6"), Mark(1, "ru", "MVO", "dts 6"), Mark(2, "ru", "MVO", "ac3 6"), Mark(3, "en", "Original", "truehd 8"))

    @Test fun newFilmStartsWithTheTop() { assertEquals(film[0], Mark.pick(film, null)); assertEquals(null, Mark.pick(emptyList(), null)) }

    @Test fun sameFile() { for (m in film) assertEquals(m, Mark.pick(film, Mark.read(m.write()))) }

    @Test fun nextEpisode() {
        val next = listOf(Mark(0, "en", "Original", "ac3 6"), Mark(1, "ru", "DUB", "ac3 6"), Mark(2, "ru", "MVO", "ac3 6"))
        assertEquals(next[0], Mark.pick(next, film[3]))
        assertEquals(next[2], Mark.pick(next, film[1]))
        // The language is not there at all.
        assertEquals(next[0], Mark.pick(next, Mark(4, "uk", "", "ac3 6")))
    }

    @Test fun linesThatLookTheSame() {
        val same = List(3) { Mark(it, "ru", "", "ac3 2") }
        assertEquals(same[1], Mark.pick(same, same[1]))
    }

    @Test fun spoilt() { assertEquals(null, Mark.read("off")); assertEquals(null, Mark.read(null)) }
}
