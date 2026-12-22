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
 * Pins [MagicDamage.spellMaxHit] to today's shipped rule, spell base plus magic damage gear,
 * whatever the magic level or rune payment, and [MagicDamage.staffCoversRunes].
 */
class MagicDamageTest {

    @Test
    fun `spell max hit is spell base plus gear damage`() {
        assertEquals(44 + 99, MagicDamage.spellMaxHit(spellBase = 44, magicLevel = 99, gearDamage = 99, paysRunes = true))
        assertEquals(32 + 31, MagicDamage.spellMaxHit(spellBase = 32, magicLevel = 70, gearDamage = 31, paysRunes = false))
        assertEquals(9, MagicDamage.spellMaxHit(spellBase = 9, magicLevel = 50, gearDamage = 0, paysRunes = false))
    }

    @Test
    fun `magic level and rune payment do not change the max hit`() {
        val expected = MagicDamage.spellMaxHit(20, 1, 40, true)
        for (level in listOf(1, 50, 99, 120)) for (runes in listOf(true, false)) {
            assertEquals(expected, MagicDamage.spellMaxHit(20, level, 40, runes))
        }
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
