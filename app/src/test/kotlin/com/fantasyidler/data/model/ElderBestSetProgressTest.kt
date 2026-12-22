package com.fantasyidler.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ElderBestSetProgressTest {
    private fun inv(vararg keys: List<String>) = keys.flatMap { it }.associateWith { 1 }

    @Test
    fun `each style complete reports that style complete`() {
        listOf(
            ElderContent.STYLE_MELEE to ElderContent.MELEE_SET,
            ElderContent.STYLE_RANGED to ElderContent.RANGED_SET,
            ElderContent.STYLE_MAGIC to ElderContent.MAGIC_SET,
        ).forEach { (style, set) ->
            val p = ElderContent.bestSetProgress(inv(set))
            assertEquals(style, p.style)
            assertEquals(set.size, p.owned)
            assertEquals(set.size, p.size)
            assertTrue(p.isComplete)
        }
    }

    @Test
    fun `empty inventory tracks melee at zero`() {
        val p = ElderContent.bestSetProgress(emptyMap())
        assertEquals(ElderContent.STYLE_MELEE, p.style)
        assertEquals(0, p.owned)
        assertEquals(8, p.size)
        assertFalse(p.isComplete)
    }

    @Test
    fun `partial mixed picks the furthest set`() {
        val p = ElderContent.bestSetProgress(inv(ElderContent.MELEE_SET.take(2), ElderContent.MAGIC_SET.take(4)))
        assertEquals(ElderContent.STYLE_MAGIC, p.style)
        assertEquals(4, p.owned)
        assertEquals(6, p.size)
    }

    @Test
    fun `ties go melee then ranged then magic`() {
        val rm = ElderContent.bestSetProgress(inv(ElderContent.RANGED_SET.take(3), ElderContent.MAGIC_SET.take(3)))
        assertEquals(ElderContent.STYLE_RANGED, rm.style)
        val mr = ElderContent.bestSetProgress(inv(ElderContent.MELEE_SET.take(4), ElderContent.MAGIC_SET.take(3)))
        assertEquals(ElderContent.STYLE_MELEE, mr.style)
    }

    @Test
    fun `a complete set beats a longer partial one`() {
        val p = ElderContent.bestSetProgress(inv(ElderContent.MELEE_SET.take(7), ElderContent.RANGED_SET))
        assertEquals(ElderContent.STYLE_RANGED, p.style)
        assertTrue(p.isComplete)
    }
}
