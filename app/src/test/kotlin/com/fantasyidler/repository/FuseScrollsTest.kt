package com.fantasyidler.repository

import com.fantasyidler.data.model.EnchantTier
import com.fantasyidler.data.model.Enchanting
import org.junit.Assert.assertEquals
import org.junit.Test

class FuseScrollsTest {

    private val mythic = EnchantTier.MYTHIC.scrollKey
    private val legendary = EnchantTier.LEGENDARY.scrollKey

    @Test
    fun `fusing into legendary needs elder essence`() {
        val inventory = mapOf(mythic to 8)
        val (made, after) = Enchanting.fuseResult(inventory, EnchantTier.MYTHIC, 2)
        assertEquals(0, made)
        assertEquals(inventory, after)
    }

    @Test
    fun `fusing into legendary uses essence per scroll made`() {
        val (made, after) = Enchanting.fuseResult(mapOf(mythic to 8, "elder_essence" to 3), EnchantTier.MYTHIC, 2)
        assertEquals(1, made)
        assertEquals(4, after[mythic])
        assertEquals(null, after["elder_essence"])
        assertEquals(1, after[legendary])
    }

    @Test
    fun `fusing below legendary needs no extra`() {
        val grand = EnchantTier.GRAND.scrollKey
        val (made, after) = Enchanting.fuseResult(mapOf(grand to 8), EnchantTier.GRAND, 2)
        assertEquals(2, made)
        assertEquals(null, after[grand])
        assertEquals(2, after[mythic])
    }
}
