package com.fantasyidler.balance

import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * The target curve for melee, ranged and magic, as DPS ratios against melee at the same stage.
 * Ships ignored: it is the goal tuning Tasks 7-9 drive to green, so the suite stays green until
 * then. Every test runs without potions and with each style's best potion, and its failure
 * message lists every miss, not just the first.
 *
 * Dungeon bands are checked per level bucket: the median ratio of a style across the bucket's
 * dungeons must sit inside the band, and each single dungeon must sit inside the band widened by
 * [DUNGEON_ENVELOPE]. Tower stages are still checked one by one against the band.
 *
 * The enchanted-vs-Elder check compares each style's primary loadout in the two endgame tiers;
 * the Elder tier wears the Elder hide set for ranged (Task 7) and the Elder robes for magic (Task 8).
 */
@Ignore("enabled in Task 9 once tuning lands")
class CombatBalanceBandsTest {

    private data class Band(val lo: Double, val hi: Double) {
        operator fun contains(v: Double) = v in lo..hi
        override fun toString() = "%.2f-%.2f".format(Locale.ROOT, lo, hi)
    }

    private data class BandRow(val ranged: Band, val magicRunes: Band, val magicFree: Band)

    private companion object {
        // Band targets (global-constraints.md), as ratios of melee DPS at the same stage.
        val EARLY = BandRow(Band(0.80, 0.95), Band(0.80, 0.95), Band(0.72, 0.90))   // levels 6-30
        val MID = BandRow(Band(0.85, 1.05), Band(0.85, 1.05), Band(0.78, 0.98))     // levels 31-59
        val CROSSOVER = BandRow(Band(0.95, 1.08), Band(0.95, 1.08), Band(0.85, 1.00)) // levels 60-70
        val LATE = BandRow(Band(1.03, 1.17), Band(1.03, 1.17), Band(0.93, 1.07))    // 71-99, Tower Elder + enchanted

        /**
         * How far one dungeon may stray outside its bucket's band. Enemy defenses differ per
         * dungeon, so dungeons of the same level legitimately favor different styles: a magic-weak
         * crowd at level 20 sits well above a magic-resistant one. The bucket median holds the
         * curve; this envelope only stops outliers.
         */
        const val DUNGEON_ENVELOPE = 0.12

        val BLADE_OIL_BAND = Band(1.07, 1.13)
        val BOSS_TTK_BAND = Band(0.80, 1.05) // style kill time as a share of melee's
        const val MELEE_BIS_MAX_RISE = 1.05
        const val EARLY_LEVELS_MAX = 5
        const val BASELINE_FLOOR = "floor_250"

        val POTION_MODES = listOf("no potions" to false, "best potions" to true)

        /** Melee's best-in-slot DPS today (fully enchanted, floor 250), per potion mode, from the baseline CSV. */
        val MELEE_BASELINE_TOWER_DPS: Map<String, Double> by lazy { readMeleeBaseline() }

        fun readMeleeBaseline(): Map<String, Double> {
            val file = listOf("docs/combat-balance/baseline/tower.csv", "../docs/combat-balance/baseline/tower.csv")
                .map(::File).firstOrNull { it.exists() } ?: error("baseline tower.csv not found")
            val rows = file.readLines().drop(1).map { it.split(",") }
            val result = rows
                .filter { it[1] == BASELINE_FLOOR && it[2] == "melee" && it[3] == "enchanted" }
                .associate { it[9] to it[7].toDouble() }
            check(result.keys == setOf("none", "best")) { "baseline melee $BASELINE_FLOOR enchanted rows missing in $file: $result" }
            return result
        }
    }

    private val data = BalanceData()

    private fun bandFor(level: Int): BandRow? = when {
        level <= EARLY_LEVELS_MAX -> null
        level <= 30 -> EARLY
        level <= 59 -> MID
        level <= 70 -> CROSSOVER
        else -> LATE
    }

    private fun mean(l: Loadout, st: Stage) = StyleDps.meanDps(l, st.spawns, st.foes, data)

    private fun ratio(l: Loadout?, st: Stage): Double? = l?.let { mean(it, st) / mean(st.melee, st) }

    private fun fmt(v: Double) = "%.3f".format(Locale.ROOT, v)

    private fun check(failures: List<String>, what: String) =
        assertTrue("$what: ${failures.size} out of band\n" + failures.joinToString("\n"), failures.isEmpty())

    /** Checks every stage that [pick] gives a band for, in both potion modes. */
    private fun checkBands(stages: (Boolean) -> List<Stage>, pick: (Stage) -> BandRow?, what: String) {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) for (st in stages(withPotions)) {
            val band = pick(st) ?: continue
            val rows = listOf(
                Triple("ranged", ratio(st.ranged, st), band.ranged),
                Triple("magic(runes)", ratio(st.magicRunes, st), band.magicRunes),
                Triple("magic(free)", ratio(st.magicFree, st), band.magicFree),
            )
            for ((style, r, b) in rows) {
                if (r != null && r !in b) misses += "[$mode] ${st.where} (L${st.level}) $style ratio ${fmt(r)} band $b"
            }
        }
        check(misses, what)
    }

    private fun dungeons(withPotions: Boolean) = StageLoadouts.dungeonStages(data, withPotions)

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /**
     * Dungeon misses for levels [lo]..[hi] in both potion modes: per style, the bucket median must
     * lie in its band and every dungeon within the band widened by [DUNGEON_ENVELOPE].
     */
    private fun dungeonBucketMisses(lo: Int, hi: Int, row: BandRow): List<String> {
        val medianMisses = mutableListOf<String>()
        val envelopeMisses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) {
            val stages = dungeons(withPotions).filter { it.level in lo..hi }
            val styles = listOf(
                Triple("ranged", row.ranged) { st: Stage -> st.ranged },
                Triple("magic(runes)", row.magicRunes) { st: Stage -> st.magicRunes },
                Triple("magic(free)", row.magicFree) { st: Stage -> st.magicFree },
            )
            for ((style, band, loadout) in styles) {
                val ratios = stages.mapNotNull { st -> ratio(loadout(st), st)?.let { st to it } }
                if (ratios.isEmpty()) continue
                val med = median(ratios.map { it.second })
                if (med !in band) medianMisses += "[$mode] L$lo-$hi $style median ${fmt(med)} band $band"
                val envelope = Band(band.lo - DUNGEON_ENVELOPE, band.hi + DUNGEON_ENVELOPE)
                for ((st, r) in ratios) {
                    if (r !in envelope) envelopeMisses += "[$mode] ${st.where} (L${st.level}) $style ratio ${fmt(r)} envelope $envelope"
                }
            }
        }
        return medianMisses.map { "median: $it" } + envelopeMisses.map { "envelope: $it" }
    }

    private fun dungeonBands(lo: Int, hi: Int, row: BandRow, what: String) =
        check(dungeonBucketMisses(lo, hi, row), what)

    @Test
    fun `early dungeons ranged and magic sit 80 to 95 percent of melee`() =
        dungeonBands(EARLY_LEVELS_MAX + 1, 30, EARLY, "dungeons L6-30")

    @Test
    fun `mid dungeons climb toward melee`() = dungeonBands(31, 59, MID, "dungeons L31-59")

    @Test
    fun `crossover dungeons level 60 to 70 sit at melee`() = dungeonBands(60, 70, CROSSOVER, "dungeons L60-70")

    @Test
    fun `late dungeons and endgame tiers sit about ten percent above melee`() {
        val misses = mutableListOf<String>()
        fun run(what: String, stages: (Boolean) -> List<Stage>, include: (Stage) -> Boolean) {
            try {
                checkBands(stages, { st -> LATE.takeIf { include(st) } }, what)
            } catch (e: AssertionError) {
                misses += e.message.orEmpty()
            }
        }
        dungeonBucketMisses(71, 99, LATE).takeIf { it.isNotEmpty() }
            ?.let { misses += "dungeons L71-99: ${it.size} out of band\n" + it.joinToString("\n") }
        run("tower elder era", { StageLoadouts.towerStages(data, it) }) { it.where.endsWith(":${StageLoadouts.ELDER}") }
        run("tower fully enchanted", { StageLoadouts.towerStages(data, it) }) { it.where.endsWith(":${StageLoadouts.ENCHANTED}") }
        assertTrue(misses.joinToString("\n\n"), misses.isEmpty())
    }

    @Test
    fun `free rune magic trails rune paying magic`() {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) {
            val stages = dungeons(withPotions) + StageLoadouts.towerStages(data, withPotions)
            for (st in stages) {
                val free = st.magicFree ?: continue
                val freeDps = mean(free, st)
                val runesDps = mean(st.magicRunes, st)
                if (freeDps > runesDps) {
                    misses += "[$mode] ${st.where} (L${st.level}) free ${fmt(freeDps)} dps > runes ${fmt(runesDps)} dps"
                }
            }
        }
        check(misses, "free rune magic")
    }

    @Test
    fun `blade oil adds seven to thirteen percent to melee`() {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) for (st in StageLoadouts.towerStages(data, withPotions)) {
            val plain = st.melee
            val r = mean(plain.copy(bladeOil = true), st) / mean(plain, st)
            if (r !in BLADE_OIL_BAND) misses += "[$mode] ${st.where} oil/no-oil ratio ${fmt(r)} band $BLADE_OIL_BAND"
        }
        check(misses, "blade oil")
    }

    @Test
    fun `enchanted crafted gear beats the elder set for each style`() {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) {
            val tiers = StageLoadouts.endgameTiers(data, withPotions)
            val st = StageLoadouts.towerStages(data, withPotions).first { it.where == "$BASELINE_FLOOR:${StageLoadouts.ELDER}" }
            fun primary(tier: String, style: String) =
                tiers.getValue(tier).first { it.style == style && (style != "magic" || it.paysRunes) }
            for (style in listOf("melee", "ranged", "magic")) {
                val enchanted = mean(primary(StageLoadouts.ENCHANTED, style), st)
                val elder = mean(primary(StageLoadouts.ELDER, style), st)
                if (enchanted <= elder) misses += "[$mode] $style enchanted ${fmt(enchanted)} dps <= elder ${fmt(elder)} dps"
            }
        }
        check(misses, "enchanted vs elder")
    }

    @Test
    fun `boss kill time for ranged and magic is 80 to 105 percent of melee`() {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) {
            val tiers = StageLoadouts.endgameTiers(data, withPotions)
            for ((boss, bd) in data.bosses) for ((tier, ls) in tiers) {
                val melee = StyleDps.bossTtkMinutes(ls.first { it.style == "melee" }, bd, data)
                val rows = listOfNotNull(
                    ls.firstOrNull { it.style == "ranged" }?.let { "ranged" to it },
                    ls.firstOrNull { it.style == "magic" && it.paysRunes }?.let { "magic(runes)" to it },
                )
                for ((style, l) in rows) {
                    val r = StyleDps.bossTtkMinutes(l, bd, data) / melee
                    if (r !in BOSS_TTK_BAND) misses += "[$mode] $boss $tier $style ttk ratio ${fmt(r)} band $BOSS_TTK_BAND"
                }
            }
        }
        check(misses, "boss kill time")
    }

    @Test
    fun `melee best in slot rises at most five percent`() {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) {
            val st = StageLoadouts.towerStages(data, withPotions).first { it.where == "$BASELINE_FLOOR:${StageLoadouts.ENCHANTED}" }
            val baseline = MELEE_BASELINE_TOWER_DPS.getValue(if (withPotions) "best" else "none")
            val r = mean(st.melee, st) / baseline
            if (r > MELEE_BIS_MAX_RISE) misses += "[$mode] melee $BASELINE_FLOOR enchanted ${fmt(r)}x baseline, max $MELEE_BIS_MAX_RISE"
        }
        check(misses, "melee best in slot")
    }

    @Test
    fun `levels one to five keep melee ahead`() {
        val misses = mutableListOf<String>()
        for ((mode, withPotions) in POTION_MODES) for (st in dungeons(withPotions).filter { it.level <= EARLY_LEVELS_MAX }) {
            listOf("ranged" to st.ranged, "magic(runes)" to st.magicRunes, "magic(free)" to st.magicFree).forEach { (style, l) ->
                val r = ratio(l, st)
                if (r != null && r >= 1.0) misses += "[$mode] ${st.where} (L${st.level}) $style ratio ${fmt(r)} must be below 1.00"
            }
        }
        check(misses, "levels 1-5")
    }
}
