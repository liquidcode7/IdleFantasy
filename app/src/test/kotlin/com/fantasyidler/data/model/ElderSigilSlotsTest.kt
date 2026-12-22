package com.fantasyidler.data.model

import com.fantasyidler.repository.isleXpMult
import com.fantasyidler.ui.viewmodel.sigilXpMult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One sigil stone per equipment slot across all three Elder sets. */
class ElderSigilSlotsTest {

    private val fullMeleeRubies = ElderContent.MELEE_SET.associateWith { "elder_ruby" }

    @Test
    fun `every Elder piece has an equipment slot`() {
        ElderContent.ALL_PIECES.forEach { key ->
            assertTrue("$key has no slot", ElderContent.PIECE_SLOTS.containsKey(key))
        }
    }

    @Test
    fun `embedding into a piece moves the stone out of the same slot in another set`() {
        val before = mapOf("elder_helm" to "elder_ruby", "elder_platebody" to "elder_emerald")

        val result = ElderContent.embedSigil(before, "elder_coif", "elder_sapphire")

        assertEquals(
            mapOf("elder_platebody" to "elder_emerald", "elder_coif" to "elder_sapphire"),
            result.embedded,
        )
        assertEquals(listOf("elder_ruby"), result.refunded)
    }

    @Test
    fun `embedding into a piece that already has a stone refunds that stone`() {
        val before = mapOf("elder_hood" to "elder_topaz")

        val result = ElderContent.embedSigil(before, "elder_hood", "elder_diamond")

        assertEquals(mapOf("elder_hood" to "elder_diamond"), result.embedded)
        assertEquals(listOf("elder_topaz"), result.refunded)
    }

    @Test
    fun `embedding into a free slot refunds nothing`() {
        val before = mapOf("elder_helm" to "elder_ruby")

        val result = ElderContent.embedSigil(before, "elder_robe_top", "elder_ruby")

        assertEquals(mapOf("elder_helm" to "elder_ruby", "elder_robe_top" to "elder_ruby"), result.embedded)
        assertEquals(emptyList<String>(), result.refunded)
    }

    @Test
    fun `stones that would move are the other pieces of the same slot`() {
        val embedded = mapOf("elder_signet_ring" to "elder_ruby", "elder_mage_ring" to "elder_topaz", "elder_amulet" to "elder_ruby")

        assertEquals(
            listOf("elder_signet_ring", "elder_mage_ring"),
            ElderContent.sameSlotStonePieces(embedded, "elder_ranger_ring"),
        )
        assertEquals(listOf("elder_mage_ring"), ElderContent.sameSlotStonePieces(embedded, "elder_signet_ring"))
    }

    @Test
    fun `a full melee save counts all eight stones`() {
        assertEquals(fullMeleeRubies, ElderContent.countedSigils(fullMeleeRubies))
    }

    @Test
    fun `stones beyond one per slot are not counted`() {
        val everyPiece = ElderContent.ALL_PIECES.associateWith { "elder_sapphire" }
        assertEquals(20, everyPiece.size)

        val counted = ElderContent.countedSigils(everyPiece)

        assertEquals(8, counted.size)
        assertEquals(ElderContent.MELEE_SET.toSet(), counted.keys)
    }

    @Test
    fun `sapphire XP multipliers stop at eight stones`() {
        val everyPiece = ElderContent.ALL_PIECES.associateWith { "elder_sapphire" }

        assertEquals(1.40, sigilXpMult(everyPiece), 1e-9)
        assertEquals(1.40, isleXpMult(1, everyPiece), 1e-9)
    }
}
