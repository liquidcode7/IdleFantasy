package com.fantasyidler.balance

import com.fantasyidler.data.json.BossData
import com.fantasyidler.data.json.EnemyData
import com.fantasyidler.data.json.EnemySpawn
import com.fantasyidler.data.json.EquipmentData
import com.fantasyidler.data.model.EnchantLine
import com.fantasyidler.data.model.Enchanting
import com.fantasyidler.simulator.ArrowStats
import com.fantasyidler.simulator.CombatSimulator
import com.fantasyidler.simulator.MagicDamage

/**
 * Expected damage per second for a [Loadout], built on the production max-hit functions
 * (CombatSimulator.meleeMaxHit / rangedMaxHit, MagicDamage.spellMaxHit) and the simulator's
 * hit-chance rule, limits and attack-speed ticks. Ported from the old MagicParityHarness.
 */
object StyleDps {

    const val DUNGEON_HIT_FLOOR = 0.15
    const val BOSS_HIT_FLOOR = 0.10
    private const val HIT_CAP = 0.95
    private const val MIN_ATTACK_SPEED_SEC = 1.2
    private const val SECONDS_PER_FRAME = 60.0

    /** Melee damage % the blade oil adds. Task 5 replaces this with BladeOil.DAMAGE_PCT. */
    private const val BLADE_OIL_DAMAGE_PCT = 0

    /** Two Legendary Empowered lines at the top roll (+40% each): the TowerScalingTest "x1.8" tier. */
    private val doubleEmpowered = List(2) { EnchantLine(effect = "empowered", tier = "legendary", value = 40, quality = 1f) }

    /** Gear sums as the session starters assemble them for CombatSimulator. */
    private data class Stats(val gearAtk: Int, val gearStr: Int, val rangedStr: Int, val magicDmg: Int, val speed: Double)

    private fun items(l: Loadout, data: BalanceData): List<EquipmentData> = l.gear.map { key ->
        val eq = data.equipment[key] ?: error("missing item $key")
        if (l.enchanted && Enchanting.canEnchant(eq)) Enchanting.applyToItem(eq, doubleEmpowered) else eq
    }

    private fun stats(l: Loadout, data: BalanceData): Stats {
        val its = items(l, data)
        val styleAtk = { it: EquipmentData ->
            when (l.style) { "ranged" -> it.rangedAttackBonus ?: 0; "magic" -> it.magicAttackBonus ?: 0; else -> 0 }
        }
        return Stats(
            gearAtk = its.sumOf { it.attackBonus + styleAtk(it) },
            gearStr = its.sumOf { it.strengthBonus },
            rangedStr = its.sumOf { it.rangedStrengthBonus ?: 0 },
            magicDmg = its.sumOf { it.magicDamageBonus ?: 0 },
            speed = (its.first().attackSpeed ?: CombatSimulator.BASE_ATTACK_SPEED_SEC)
                .coerceIn(MIN_ATTACK_SPEED_SEC, CombatSimulator.BASE_ATTACK_SPEED_SEC),
        )
    }

    private fun potionBonus(l: Loadout, stat: String, data: BalanceData): Int =
        l.potion?.let { data.herblore[it] ?: error("unknown potion $it") }?.effects?.get(stat) ?: 0

    /** Magic level fed to MagicDamage.spellMaxHit: level plus the loadout's magic potion. */
    fun magicLevelFor(l: Loadout, data: BalanceData): Int = l.level + potionBonus(l, "magic", data)

    /** The style's accuracy level before gear: level plus that style's potion. */
    private fun attackLevel(l: Loadout, data: BalanceData): Int = l.level + when (l.style) {
        "ranged" -> potionBonus(l, "ranged", data)
        "magic" -> potionBonus(l, "magic", data)
        else -> potionBonus(l, "attack", data)
    }

    fun maxHit(l: Loadout, data: BalanceData): Int = maxHit(l, stats(l, data), data)

    private fun maxHit(l: Loadout, s: Stats, data: BalanceData): Int = when (l.style) {
        "ranged" -> CombatSimulator.rangedMaxHit(
            l.level + potionBonus(l, "ranged", data), s.rangedStr,
            l.arrow?.let { ArrowStats.STRENGTH_BONUS.getValue(it) } ?: 0,
        )
        "magic" -> {
            val spell = data.spells.getValue(l.spell ?: error("magic loadout without a spell"))
            MagicDamage.spellMaxHit(spell.maxHit, magicLevelFor(l, data), s.magicDmg, l.paysRunes).coerceAtLeast(1)
        }
        "melee" -> CombatSimulator.meleeMaxHit(
            effStrength = l.level + potionBonus(l, "strength", data) + s.gearStr,
            strengthBonus = s.gearStr,
            meleeDamagePct = if (l.bladeOil) BLADE_OIL_DAMAGE_PCT else 0,
        )
        else -> error("unknown style ${l.style}")
    }

    /** CombatSimulator's player hit chance, limited to [floor]..95%. */
    fun hitChance(effAtk: Int, def: Int, floor: Double): Double = when {
        effAtk > def -> 1.0 - def / (2.0 * effAtk.coerceAtLeast(1))
        else -> effAtk / (2.0 * def.coerceAtLeast(1))
    }.coerceIn(floor, HIT_CAP)

    /** The defense stat [l] attacks: melee uses strength or attack defense by its weapon's style. */
    private fun defenseFor(l: Loadout, data: BalanceData, atk: Int, str: Int, rng: Int, mag: Int): Int = when (l.style) {
        "ranged" -> rng
        "magic" -> mag
        else -> if (data.equipment.getValue(l.gear.first()).combatStyle == "strength") str else atk
    }

    /** Hit chance x mean roll (max / 2) x swings per second (ticks per frame / 60). */
    private fun dps(l: Loadout, s: Stats, def: Int, floor: Double, data: BalanceData): Double =
        hitChance(attackLevel(l, data) + s.gearAtk, def, floor) * maxHit(l, s, data) / 2.0 *
            CombatSimulator.playerTicksPerFrame(s.speed) / SECONDS_PER_FRAME

    /** Spawn-weighted expected DPS against [spawns] (dungeon and Tower hit floor, 15%). */
    fun meanDps(l: Loadout, spawns: List<EnemySpawn>, foes: Map<String, EnemyData>, data: BalanceData): Double {
        val s = stats(l, data)
        val total = spawns.sumOf { it.weight }.toDouble()
        return spawns.sumOf { sp ->
            val d = foes.getValue(sp.enemy).defensiveStats
            dps(l, s, defenseFor(l, data, d.attackDefense, d.strengthDefense, d.rangedDefense, d.magicDefense), DUNGEON_HIT_FLOOR, data) *
                sp.weight / total
        }
    }

    fun bossDps(l: Loadout, boss: BossData, data: BalanceData): Double {
        val d = boss.defensiveStats
        return dps(l, stats(l, data), defenseFor(l, data, d.attackDefense, d.strengthDefense, d.rangedDefense, d.magicDefense), BOSS_HIT_FLOOR, data)
    }

    /** Solo time to kill [boss] in minutes at expected DPS (boss hit floor, 10%). */
    fun bossTtkMinutes(l: Loadout, boss: BossData, data: BalanceData): Double = boss.hp / bossDps(l, boss, data) / SECONDS_PER_FRAME
}
