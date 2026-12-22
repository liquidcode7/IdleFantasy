package com.fantasyidler.ui.viewmodel

import com.fantasyidler.data.model.ElderContent
import com.fantasyidler.data.model.ElderQuests
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ElderArmorMasterRecipesTest {

    private fun dataFile(name: String): File =
        listOf("src/main/assets/data/$name", "app/src/main/assets/data/$name")
            .map(::File).firstOrNull(File::exists)
            ?: error("Could not locate $name from ${File(".").absolutePath}")

    private fun load(name: String): JsonObject =
        Json.parseToJsonElement(dataFile(name).readText()).jsonObject

    private val equipment = load("equipment.json")
    private val smithing = load("recipes/smithing.json")
    private val crafting = load("recipes/crafting.json")

    /** Melee Elder pieces are smithed, so they are checked against smithing.json; ranged and magic pieces against crafting.json. */
    private fun sourceFor(r: ElderRecipe): JsonObject =
        (if (r.style == ElderContent.STYLE_MELEE) smithing else crafting)
            .getValue(r.key).jsonObject

    private fun materialsOf(recipe: JsonObject): Map<String, Int> =
        recipe.getValue("materials").jsonObject.mapValues { it.value.jsonPrimitive.int }

    @Test
    fun `every elder recipe has an equipment entry and a recipe entry with the same materials`() {
        ELDER_RECIPES.forEach { r ->
            assertTrue("${r.key} missing from equipment.json", equipment.containsKey(r.key))
            val source = if (r.style == ElderContent.STYLE_MELEE) smithing else crafting
            assertTrue("${r.key} missing from its recipe file", source.containsKey(r.key))
            assertEquals("${r.key} materials drifted", materialsOf(sourceFor(r)), r.materials.toMap())
        }
    }

    @Test
    fun `every elder recipe key starts with elder_ so enchanting excludes it`() {
        ELDER_RECIPES.forEach { assertTrue(it.key, it.key.startsWith("elder_")) }
    }

    @Test
    fun `each style has head body legs boots ring and necklace`() {
        val core = setOf("Head", "Body", "Legs", "Boots", "Ring", "Necklace")
        listOf(ElderContent.STYLE_MELEE, ElderContent.STYLE_RANGED, ElderContent.STYLE_MAGIC).forEach { style ->
            val slots = ELDER_RECIPES.filter { it.style == style }.map { it.slot }
            assertTrue("$style missing core slots", slots.containsAll(core))
            assertEquals("$style has duplicate slots", slots.size, slots.toSet().size)
        }
        assertEquals(
            setOf("Head", "Body", "Legs", "Boots", "Ring", "Necklace", "Cape", "Shield"),
            ELDER_RECIPES.filter { it.style == ElderContent.STYLE_MELEE }.map { it.slot }.toSet(),
        )
        assertEquals(8, ELDER_RECIPES.count { it.style == ElderContent.STYLE_MELEE })
        assertEquals(6, ELDER_RECIPES.count { it.style == ElderContent.STYLE_RANGED })
        assertEquals(6, ELDER_RECIPES.count { it.style == ElderContent.STYLE_MAGIC })
    }

    @Test
    fun `recipe keys are unique and match the ElderContent set lists`() {
        assertEquals(ELDER_RECIPES.size, ELDER_RECIPES.map { it.key }.toSet().size)
        assertEquals(ElderContent.MELEE_SET.toSet(), ELDER_RECIPES.filter { it.style == ElderContent.STYLE_MELEE }.map { it.key }.toSet())
        assertEquals(ElderContent.RANGED_SET.toSet(), ELDER_RECIPES.filter { it.style == ElderContent.STYLE_RANGED }.map { it.key }.toSet())
        assertEquals(ElderContent.MAGIC_SET.toSet(), ELDER_RECIPES.filter { it.style == ElderContent.STYLE_MAGIC }.map { it.key }.toSet())
    }

    @Test
    fun `crafted state is per piece key`() {
        val inv = mapOf("elder_helm" to 1)
        assertTrue(isCrafted(inv, "elder_helm"))
        assertFalse(isCrafted(inv, "elder_coif"))
        assertFalse(isCrafted(inv, "elder_hood"))
        assertFalse(isCrafted(mapOf("elder_helm" to 0), "elder_helm"))
    }

    @Test
    fun `a full set of any one style counts as the elder set`() {
        assertFalse(ElderContent.hasFullSet(emptyMap()))
        ElderContent.ALL_SETS.forEach { set ->
            assertTrue(ElderContent.hasFullSet(set.associateWith { 1 }))
            assertFalse(ElderContent.hasFullSet(set.drop(1).associateWith { 1 }))
        }
        val mixed = (ElderContent.MELEE_SET.take(4) + ElderContent.MAGIC_SET.take(3)).associateWith { 1 }
        assertFalse(ElderContent.hasFullSet(mixed))
    }

    @Test
    fun `full set quest completes on any complete style and never on a partial set`() {
        val quest = ElderQuests.CHAIN.first { it.id == "act4_full_set" }
        fun snap(inv: Map<String, Int>) = ElderQuests.Snapshot(emptyMap(), emptyMap(), inv)
        ElderContent.ALL_SETS.forEach { set ->
            assertTrue(quest.counter(snap(set.associateWith { 1 })) >= quest.target)
            assertTrue(quest.counter(snap(set.drop(1).associateWith { 1 })) < quest.target)
        }
    }

    @Test
    fun `all elder pieces are excluded from enchanting by prefix and hidden before the isle`() {
        ElderContent.ALL_PIECES.forEach { assertTrue(it, it.startsWith("elder_")) }
        ElderContent.ALL_PIECES.forEach {
            assertTrue("$it not hidden pre-isle", it in com.fantasyidler.ui.viewmodel.profile.ArmoryViewModel.ELDER_ISLE_ITEM_KEYS)
        }
    }
}
