package com.fantasyidler.simulator

import com.fantasyidler.data.json.EquipmentData
import com.fantasyidler.data.json.SpellData
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Pins [MagicDamage.spellMaxHit] to melee's level-and-gear shape, and
 * [MagicDamage.staffCoversRunes] to shipped staff data.
 */
class MagicDamageTest {

    @Test
    fun `spell max hit matches hand-computed values at the starting constants`() {
        // Literals assume GEAR_OFFSET = 64, CURVE_DIVISOR = 640, RUNE_COST_BONUS_PCT = 10.
        // 44 + (99+99)*(99+64)*110/64000 = 44 + 3550140/64000 = 44 + 55
        assertEquals(99, MagicDamage.spellMaxHit(spellBase = 44, magicLevel = 99, gearDamage = 99, paysRunes = true))
        // 32 + (70+31)*(31+64)*100/64000 = 32 + 959500/64000 = 32 + 14
        assertEquals(46, MagicDamage.spellMaxHit(spellBase = 32, magicLevel = 70, gearDamage = 31, paysRunes = false))
        // 9 + (50+0)*64*100/64000 = 9 + 5
        assertEquals(14, MagicDamage.spellMaxHit(spellBase = 9, magicLevel = 50, gearDamage = 0, paysRunes = false))
    }

    @Test
    fun `spell max hit follows the formula symbolically`() {
        val level = 80
        val gear = 60
        val base = 25
        val curve = (level + gear).toLong() * (gear + MagicDamage.GEAR_OFFSET)
        val free = base + (curve * 100 / (MagicDamage.CURVE_DIVISOR * 100L)).toInt()
        val paying = base + (curve * (100 + MagicDamage.RUNE_COST_BONUS_PCT) /
            (MagicDamage.CURVE_DIVISOR * 100L)).toInt()
        assertEquals(free, MagicDamage.spellMaxHit(base, level, gear, paysRunes = false))
        assertEquals(paying, MagicDamage.spellMaxHit(base, level, gear, paysRunes = true))
    }

    @Test
    fun `max hit never falls as magic level or gear damage rises`() {
        for (runes in listOf(true, false)) {
            for (gear in 0..400 step 10) {
                var previous = 0
                for (level in 1..120) {
                    val hit = MagicDamage.spellMaxHit(30, level, gear, runes)
                    assertTrue("level $level gear $gear runes $runes", hit >= previous)
                    previous = hit
                }
            }
            for (level in 1..120 step 7) {
                var previous = 0
                for (gear in 0..400) {
                    val hit = MagicDamage.spellMaxHit(30, level, gear, runes)
                    assertTrue("level $level gear $gear runes $runes", hit >= previous)
                    previous = hit
                }
            }
        }
    }

    @Test
    fun `paying runes never lowers the max hit`() {
        for (level in 1..120 step 7) for (gear in 0..400 step 9) {
            assertTrue(
                MagicDamage.spellMaxHit(30, level, gear, true) >= MagicDamage.spellMaxHit(30, level, gear, false),
            )
        }
    }

    @Test
    fun `extreme inputs do not overflow`() {
        assertTrue(MagicDamage.spellMaxHit(100, 5000, 100_000, true) > 0)
    }

    @Test
    fun `staff covers runes for all or its own rune type`() {
        val bloodWave = spells.getValue("blood_wave")
        assertTrue(MagicDamage.staffCoversRunes(equipment.getValue("void_staff"), bloodWave))
        assertTrue(MagicDamage.staffCoversRunes(equipment.getValue("staff_of_blood"), bloodWave))
        assertFalse(MagicDamage.staffCoversRunes(equipment.getValue("staff_of_death"), bloodWave))
        assertFalse(MagicDamage.staffCoversRunes(equipment.getValue("trident_of_the_seas"), bloodWave))
        assertFalse(MagicDamage.staffCoversRunes(null, bloodWave))
        assertFalse(MagicDamage.staffCoversRunes(equipment.getValue("void_staff"), null))
    }

    private val json = Json { ignoreUnknownKeys = true }
    private fun dataFile(name: String): File =
        listOf("src/main/assets/data/$name", "app/src/main/assets/data/$name")
            .map(::File).firstOrNull { it.exists() } ?: error("Could not locate asset $name")

    private val equipment: Map<String, EquipmentData> by lazy { json.decodeFromString(dataFile("equipment.json").readText()) }
    private val spells: Map<String, SpellData> by lazy { json.decodeFromString(dataFile("spells.json").readText()) }
}
