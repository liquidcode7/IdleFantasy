package com.fantasyidler.balance

import com.fantasyidler.simulator.TowerScaling
import org.junit.Assume
import org.junit.Test
import java.io.File

/**
 * Opt-in sweep that writes the balance tables. Skipped unless BALANCE_SWEEP=1:
 *   BALANCE_SWEEP=1 ./gradlew testDebugUnitTest --tests '*CombatBalanceSweep*'
 * Output: app/build/balance/{dungeons,tower,bosses}.csv, each run once without potions
 * and once with each style's best potion (`potions` column: none|best).
 */
class CombatBalanceSweep {

    private val data = BalanceData()

    private val potionModes = listOf("none" to false, "best" to true)

    @Test
    fun writeSweep() {
        Assume.assumeTrue("set BALANCE_SWEEP=1 to write the balance tables", System.getenv("BALANCE_SWEEP") == "1")
        val out = File("build/balance").apply { mkdirs() }

        val dungeons = dungeonRows()
        val tower = towerRows()
        val bosses = bossRows()
        val ladder = ladderRows()
        File(out, "dungeons.csv").writeText(SweepRow.toCsv(SweepRow.DUNGEON, dungeons))
        File(out, "tower.csv").writeText(SweepRow.toCsv(SweepRow.TOWER, tower))
        File(out, "bosses.csv").writeText(SweepRow.toCsv(SweepRow.BOSS, bosses))
        File(out, "ladder.csv").writeText(SweepRow.toCsv(SweepRow.LADDER, ladder))
        println("balance sweep written to ${out.absolutePath}")

        val before = listOf(SweepRow.DUNGEON to "dungeons.csv", SweepRow.TOWER to "tower.csv", SweepRow.BOSS to "bosses.csv")
            .flatMap { (section, name) -> SweepRow.readCsv(section, baselineFile(name)) }
        BalanceReport.write(before, dungeons + tower + bosses + ladder, out)
        println("balance report written to ${out.absolutePath}")
    }

    /** `docs/combat-balance/baseline/<name>`, found from the repo root or the `app/` module dir. */
    private fun baselineFile(name: String): File =
        listOf("docs/combat-balance/baseline/$name", "../docs/combat-balance/baseline/$name")
            .map(::File).firstOrNull { it.exists() } ?: error("baseline $name not found")

    /** A stage plus every loadout to print for it (endgame tiers carry extra magic rows). */
    private data class StageRows(val stage: Stage, val loadouts: List<Loadout>, val tier: String? = null)

    private fun dungeonRows(): List<SweepRow> = stageRows(SweepRow.DUNGEON, endgame = false) { withPotions ->
        StageLoadouts.dungeonStages(data, withPotions).map { st ->
            StageRows(st, listOfNotNull(st.melee, st.ranged, st.magicRunes, st.magicFree))
        }
    }

    private fun towerRows(): List<SweepRow> = stageRows(SweepRow.TOWER, endgame = true) { withPotions ->
        val tiers = StageLoadouts.endgameTiers(data, withPotions)
        StageLoadouts.towerStages(data, withPotions).map { st ->
            val tier = st.where.substringAfter(":")
            StageRows(st, tiers.getValue(tier), tier)
        }
    }

    private fun stageRows(section: String, endgame: Boolean, build: (Boolean) -> List<StageRows>): List<SweepRow> {
        val rows = mutableListOf<SweepRow>()
        for ((mode, withPotions) in potionModes) for (sr in build(withPotions)) {
            val st = sr.stage
            val meleeDps = StyleDps.meanDps(st.melee, st.spawns, st.foes, data)
            for (l in sr.loadouts) {
                val dps = StyleDps.meanDps(l, st.spawns, st.foes, data)
                val where = if (endgame) st.where.substringBefore(":") else st.where
                rows += row(section, st.level, where, l, variant(l, sr.tier), StyleDps.maxHit(l, data), dps, dps / meleeDps, mode)
            }
        }
        return rows
    }

    private fun bossRows(): List<SweepRow> {
        val rows = mutableListOf<SweepRow>()
        for ((mode, withPotions) in potionModes) {
            val tiers = StageLoadouts.endgameTiers(data, withPotions)
            for ((key, boss) in data.bosses) for ((tier, ls) in tiers) {
                val meleeDps = StyleDps.bossDps(ls.first { it.style == "melee" }, boss, data)
                for (l in ls) {
                    val dps = StyleDps.bossDps(l, boss, data)
                    rows += row(SweepRow.BOSS, l.level, key, l, variant(l, tier), StyleDps.maxHit(l, data), dps, dps / meleeDps,
                        mode, ttk = StyleDps.bossTtkMinutes(l, boss, data))
                }
            }
        }
        return rows
    }

    /**
     * The gear ladder: a level-99 player (no potions) wearing the best gear obtainable at each
     * [LADDER_STEPS] dungeon level, then the Elder and enchanted tiers, all fought against the
     * Tower floor [LADDER_FLOOR] spawns. `where` is the step label, `variant` the step's order.
     */
    private fun ladderRows(): List<SweepRow> {
        val floorSpawns = TowerScaling.tierFor(LADDER_FLOOR)
        val foes = TowerScaling.scaledEnemies(LADDER_FLOOR, data.enemies)
        val dungeonSteps = LADDER_STEPS.map { target ->
            val st = StageLoadouts.dungeonStages(data, false).filter { it.level <= target }.maxByOrNull { it.level }
                ?: error("no dungeon stage at or below level $target")
            "crafted:$target" to listOfNotNull(st.melee, st.ranged, st.magicRunes).map { it.copy(level = LADDER_LEVEL) }
        }
        val tierSteps = StageLoadouts.endgameTiers(data, false).map { (tier, ls) -> tier to ls }
        val rows = mutableListOf<SweepRow>()
        for ((step, ls) in dungeonSteps + tierSteps) {
            val meleeDps = StyleDps.meanDps(ls.first { it.style == "melee" }, floorSpawns, foes, data)
            val primary = ls.filter { it.style != "magic" || it.paysRunes }.let { all ->
                listOf("melee", "ranged", "magic").mapNotNull { s -> all.firstOrNull { it.style == s } }
            }
            for (l in primary) {
                val dps = StyleDps.meanDps(l, floorSpawns, foes, data)
                rows += row(SweepRow.LADDER, LADDER_LEVEL, step, l, step, StyleDps.maxHit(l, data), dps, dps / meleeDps, "none")
            }
        }
        return rows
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

    private fun row(
        section: String, level: Int, where: String, l: Loadout, variant: String, maxHit: Int,
        dps: Double, ratio: Double, potions: String, ttk: Double? = null,
    ) = SweepRow(
        section = section, level = level, where = where, style = l.style, variant = variant, potions = potions,
        maxHit = maxHit, dps = dps, ratioVsMelee = ratio, ttkMinutes = ttk,
        weapon = l.gear.first(), ammoOrSpell = l.spell ?: l.arrow ?: "",
    )

    private companion object {
        const val LADDER_LEVEL = 99
        const val LADDER_FLOOR = 250
        val LADDER_STEPS = listOf(30, 60, 85, 99)
    }
}
