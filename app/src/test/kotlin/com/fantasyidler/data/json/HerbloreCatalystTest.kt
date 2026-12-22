package com.fantasyidler.data.json

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Ash only enhances recipes that have potion effects; Elder Blade Oil has none. */
class HerbloreCatalystTest {

    private val recipes: Map<String, HerbloreRecipe> by lazy {
        val file = listOf(
            "src/main/assets/data/recipes/herblore.json",
            "app/src/main/assets/data/recipes/herblore.json",
        ).map(::File).first { it.exists() }
        Json { ignoreUnknownKeys = true }.decodeFromString(file.readText())
    }

    @Test
    fun `potions take a catalyst and the oil does not`() {
        assertTrue(HerbloreCatalyst.applies(recipes.getValue("super_strength_potion").effects))
        assertFalse(HerbloreCatalyst.applies(recipes.getValue("elder_blade_oil").effects))
    }

    @Test
    fun `ash on a potion makes the enhanced potion`() {
        val effects = recipes.getValue("super_strength_potion").effects
        assertEquals("enhanced_super_strength_potion", HerbloreCatalyst.outputKey("super_strength_potion", effects, "magic_ashes"))
        assertEquals("super_strength_potion", HerbloreCatalyst.outputKey("super_strength_potion", effects, null))
    }

    @Test
    fun `ash on the oil still makes plain oil`() {
        val effects = recipes.getValue("elder_blade_oil").effects
        assertEquals("elder_blade_oil", HerbloreCatalyst.outputKey("elder_blade_oil", effects, "magic_ashes"))
    }
}
