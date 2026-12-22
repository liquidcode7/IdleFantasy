package com.fantasyidler.balance

import org.junit.Assume
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Opt-in sweep that writes the balance tables. Skipped unless BALANCE_SWEEP=1:
 *   BALANCE_SWEEP=1 ./gradlew testDebugUnitTest --tests '*CombatBalanceSweep*'
 * Output: app/build/balance/{dungeons,tower,bosses}.csv, each run once without potions
 * and once with each style's best potion (`potions` column: none|best).
 */
class CombatBalanceSweep {

    private val data = BalanceData()

    private val header = "level,where,style,variant,weapon,ammo_or_spell,max_hit,dps,ratio_vs_melee"
    private val potionModes = listOf("none" to false, "best" to true)

    @Test
    fun writeSweep() {
        Assume.assumeTrue("set BALANCE_SWEEP=1 to write the balance tables", System.getenv("BALANCE_SWEEP") == "1")
        val out = File("build/balance").apply { mkdirs() }

        File(out, "dungeons.csv").writeText(stageCsv { StageLoadouts.dungeonStages(data, it) })
        File(out, "tower.csv").writeText(stageCsv(endgame = true) { withPotions ->
            val tiers = StageLoadouts.endgameTiers(data, withPotions)
            StageLoadouts.towerStages(data, withPotions).map { st ->
                val tier = st.where.substringAfter(":")
                StageRows(st, tiers.getValue(tier), tier)
            }
        })
        File(out, "bosses.csv").writeText(bossCsv())
        println("balance sweep written to ${out.absolutePath}")
    }

    /** A stage plus every loadout to print for it (endgame tiers carry extra magic rows). */
    private data class StageRows(val stage: Stage, val loadouts: List<Loadout>, val tier: String? = null)

    private fun stageCsv(build: (Boolean) -> List<Stage>): String = stageCsv(endgame = false) { withPotions ->
        build(withPotions).map { st -> StageRows(st, listOfNotNull(st.melee, st.ranged, st.magicRunes, st.magicFree)) }
    }

    private fun stageCsv(endgame: Boolean, build: (Boolean) -> List<StageRows>): String {
        val rows = mutableListOf("$header,potions")
        for ((mode, withPotions) in potionModes) for (sr in build(withPotions)) {
            val st = sr.stage
            val meleeDps = StyleDps.meanDps(st.melee, st.spawns, st.foes, data)
            for (l in sr.loadouts) {
                val dps = StyleDps.meanDps(l, st.spawns, st.foes, data)
                val where = if (endgame) st.where.substringBefore(":") else st.where
                rows += row(st.level, where, l, variant(l, sr.tier), StyleDps.maxHit(l, data), dps, dps / meleeDps, mode)
            }
        }
        return rows.joinToString("\n", postfix = "\n")
    }

    private fun bossCsv(): String {
        val rows = mutableListOf("$header,ttk_min,potions")
        for ((mode, withPotions) in potionModes) {
            val tiers = StageLoadouts.endgameTiers(data, withPotions)
            for ((key, boss) in data.bosses) for ((tier, ls) in tiers) {
                val meleeDps = StyleDps.bossDps(ls.first { it.style == "melee" }, boss, data)
                for (l in ls) {
                    val dps = StyleDps.bossDps(l, boss, data)
                    rows += row(l.level, key, l, variant(l, tier), StyleDps.maxHit(l, data), dps, dps / meleeDps,
                        fmt("%.2f", StyleDps.bossTtkMinutes(l, boss, data)), mode)
                }
            }
        }
        return rows.joinToString("\n", postfix = "\n")
    }

    /**
     * Dungeons: "runes"/"free" for magic, empty otherwise. Endgame: "<tier>" or
     * "<tier>:runes@<body>" so the two heirloom-staff rows of a tier stay distinct.
     */
    private fun variant(l: Loadout, tier: String?): String {
        val magic = if (l.style == "magic") (if (l.paysRunes) "runes" else "free") else ""
        if (tier == null) return magic
        return if (magic.isEmpty()) tier else "$tier:$magic@${l.gear[2]}"
    }

    private fun row(level: Int, where: String, l: Loadout, variant: String, maxHit: Int, dps: Double, ratio: Double, vararg tail: Any): String =
        (listOf(level, where, l.style, variant, l.gear.first(), l.spell ?: l.arrow ?: "", maxHit, fmt("%.2f", dps), fmt("%.3f", ratio)) + tail)
            .joinToString(",")

    private fun fmt(pattern: String, v: Double): String = String.format(Locale.ROOT, pattern, v)
}
