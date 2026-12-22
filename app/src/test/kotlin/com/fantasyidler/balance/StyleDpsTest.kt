package com.fantasyidler.balance

import com.fantasyidler.simulator.MagicDamage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fast checks on the balance model itself; the full sweep is opt-in (CombatBalanceSweep). */
class StyleDpsTest {

    private val data = BalanceData()

    @Test
    fun `melee max hit follows the simulator formula with potion strength`() {
        val gear = listOf("runite_warhammer")
        val str = data.equipment.getValue("runite_warhammer").strengthBonus
        val plain = Loadout("melee", 70, gear)
        assertEquals(1 + (70 + str) * (str + 64) / 640, StyleDps.maxHit(plain, data))
        val potted = plain.copy(potion = "super_strength_potion")
        assertEquals(1 + (70 + 8 + str) * (str + 64) / 640, StyleDps.maxHit(potted, data))
    }

    @Test
    fun `magic max hit uses the shared formula with the magic potion added to level`() {
        val l = Loadout("magic", 70, listOf("staff_of_blood"), spell = "chaos_wave", paysRunes = true)
        val base = data.spells.getValue("chaos_wave").maxHit
        val gear = data.equipment.getValue("staff_of_blood").magicDamageBonus ?: 0
        assertEquals(MagicDamage.spellMaxHit(base, 70, gear, true), StyleDps.maxHit(l, data))
        val potted = l.copy(potion = "magic_potion")
        val bonus = data.herblore.getValue("magic_potion").effects.getValue("magic")
        assertEquals(MagicDamage.spellMaxHit(base, 70 + bonus, gear, true), StyleDps.maxHit(potted, data))
    }

    @Test
    fun `best potion follows herblore level`() {
        assertNull(StageLoadouts.bestPotion(data, "magic", 37))
        assertEquals("magic_potion", StageLoadouts.bestPotion(data, "magic", 38))
        assertEquals("super_strength_potion", StageLoadouts.bestPotion(data, "melee", 60))
        assertEquals("overload_potion", StageLoadouts.bestPotion(data, "ranged", 96))
    }

    @Test
    fun `dungeon stages leave out raid-only, tower, heirloom and Elder items`() {
        val stages = StageLoadouts.dungeonStages(data, withPotions = false)
        val gear = stages.flatMap { st -> listOfNotNull(st.melee, st.ranged, st.magicRunes, st.magicFree).flatMap { it.gear } }
        assertTrue(gear.none { it.startsWith("elder_") || it.startsWith("heirloom_") || it.startsWith("tower_") })
        assertTrue(stages.all { it.melee.potion == null })
        assertEquals(99, stages.last().level)
    }

    @Test
    fun `potions raise every style's expected damage`() {
        val stage = StageLoadouts.dungeonStages(data, withPotions = true).last()
        val bare = StageLoadouts.dungeonStages(data, withPotions = false).last()
        for ((p, b) in listOf(stage.melee to bare.melee, stage.ranged!! to bare.ranged!!, stage.magicRunes to bare.magicRunes)) {
            assertTrue(StyleDps.meanDps(p, stage.spawns, stage.foes, data) > StyleDps.meanDps(b, bare.spawns, bare.foes, data))
        }
    }
}
