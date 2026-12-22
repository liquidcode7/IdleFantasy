package com.fantasyidler.simulator

import com.fantasyidler.data.json.DungeonData
import com.fantasyidler.data.json.EnemyCombatStats
import com.fantasyidler.data.json.EnemyData
import com.fantasyidler.data.json.EnemyDefensiveStats
import com.fantasyidler.data.json.EnemySpawn
import com.fantasyidler.data.json.HerbloreRecipe
import com.fantasyidler.repository.potionEffectsFrom
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Elder Blade Oil: who it applies to, that it is no potion, and that it raises melee max hit. */
class BladeOilTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun herbloreRecipes(): Map<String, HerbloreRecipe> {
        val file = listOf(
            "src/main/assets/data/recipes/herblore.json",
            "app/src/main/assets/data/recipes/herblore.json",
        ).map(::File).first { it.exists() }
        return json.decodeFromString(file.readText())
    }

    /** An unkillable wall, so every swing lands on a living enemy and playerHits records full max hits. */
    private val golem = EnemyData(
        name = "golem",
        displayName = "Golem",
        hp = 1_000_000,
        combatStats = EnemyCombatStats(
            attackLevel = 1, strengthLevel = 1, defenseLevel = 1,
            attackBonus = 0, strengthBonus = 0,
        ),
        defensiveStats = EnemyDefensiveStats(
            attackDefense = 0, strengthDefense = 0, rangedDefense = 0, magicDefense = 0,
        ),
        xpDrops = mapOf("combat" to 20),
    )

    private fun biggestHit(meleeDamagePct: Int): Int = CombatSimulator.simulateDungeon(
        dungeon = DungeonData(
            name = "wall",
            displayName = "Wall",
            description = "",
            recommendedLevel = 1,
            encounterRate = 1.0,
            enemySpawns = listOf(EnemySpawn("golem", 1)),
        ),
        enemies = mapOf("golem" to golem),
        playerAttack = 99,
        playerStrength = 99,
        playerDefence = 99,
        playerHp = 999,
        weaponStrengthBonus = 195,
        meleeDamagePct = meleeDamagePct,
        random = Random(5),
    ).frames.maxOf { frame -> frame.playerHits.maxOrNull() ?: 0 }

    @Test
    fun `oil applies only to melee styles`() {
        assertFalse(BladeOil.appliesTo("ranged"))
        assertFalse(BladeOil.appliesTo("magic"))
        assertTrue(BladeOil.appliesTo("strength"))
        assertTrue(BladeOil.appliesTo("attack"))
        assertTrue(BladeOil.appliesTo("melee"))
    }

    @Test
    fun `no oil means no bonus`() {
        assertEquals(0, BladeOil.damagePctFor("strength", 0))
        assertEquals(BladeOil.DAMAGE_PCT, BladeOil.damagePctFor("strength", 1))
        assertEquals(0, BladeOil.damagePctFor("ranged", 5))
        assertEquals(0, BladeOil.damagePctFor("magic", 5))
    }

    @Test
    fun `oil is not a potion`() {
        val recipes = herbloreRecipes()
        assertTrue("shipped herblore.json lacks the oil recipe", BladeOil.ITEM_KEY in recipes)
        val potions = potionEffectsFrom(recipes)
        assertFalse(BladeOil.ITEM_KEY in potions)
        assertFalse("enhanced_${BladeOil.ITEM_KEY}" in potions)
        assertTrue("overload_potion" in potions)
        assertTrue("enhanced_overload_potion" in potions)
    }

    @Test
    fun `simulated melee with oil hits harder`() {
        val plain = biggestHit(meleeDamagePct = 0)
        val oiled = biggestHit(meleeDamagePct = BladeOil.DAMAGE_PCT)
        assertTrue("expected ~+10% max hit, got plain=$plain oiled=$oiled", oiled >= plain * 1.09)
    }
}
