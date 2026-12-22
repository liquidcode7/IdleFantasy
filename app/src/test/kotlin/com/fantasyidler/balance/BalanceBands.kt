package com.fantasyidler.balance

import java.util.Locale

/** An inclusive ratio band, e.g. 0.80-0.95 of melee's DPS. */
data class RatioBand(val lo: Double, val hi: Double) {
    operator fun contains(v: Double) = v in lo..hi
    fun widened(by: Double) = RatioBand(lo - by, hi + by)
    override fun toString() = "%.2f-%.2f".format(Locale.ROOT, lo, hi)
}

/** The three bands a stage is checked against: ranged, magic paying runes, magic with free runes. */
data class BandRow(val ranged: RatioBand, val magicRunes: RatioBand, val magicFree: RatioBand)

/** A dungeon level bucket [lo]..[hi] and its band row. */
data class Bucket(val lo: Int, val hi: Int, val row: BandRow) {
    val label get() = "L$lo-$hi"
}

/**
 * The target curve (global-constraints.md) shared by [CombatBalanceBandsTest] and the report, so the
 * test and the charts cannot drift apart. All values are DPS ratios against melee at the same stage.
 */
object BalanceBands {
    val EARLY = BandRow(RatioBand(0.80, 0.95), RatioBand(0.80, 0.95), RatioBand(0.72, 0.90))   // levels 6-30
    val MID = BandRow(RatioBand(0.85, 1.05), RatioBand(0.85, 1.05), RatioBand(0.78, 0.98))     // levels 31-59
    val CROSSOVER = BandRow(RatioBand(0.95, 1.08), RatioBand(0.95, 1.08), RatioBand(0.85, 1.00)) // levels 60-70
    val LATE = BandRow(RatioBand(1.03, 1.17), RatioBand(1.03, 1.17), RatioBand(0.93, 1.07))    // 71-99, Tower Elder + enchanted

    const val EARLY_LEVELS_MAX = 5

    /**
     * How far one dungeon may stray outside its bucket's band. Enemy defenses differ per
     * dungeon, so dungeons of the same level legitimately favor different styles: a magic-weak
     * crowd at level 20 sits well above a magic-resistant one. The bucket median holds the
     * curve; this envelope only stops outliers.
     */
    const val DUNGEON_ENVELOPE = 0.12

    val DUNGEON_BUCKETS = listOf(
        Bucket(EARLY_LEVELS_MAX + 1, 30, EARLY),
        Bucket(31, 59, MID),
        Bucket(60, 70, CROSSOVER),
        Bucket(71, 99, LATE),
    )

    val BLADE_OIL_BAND = RatioBand(1.07, 1.13)
    val BOSS_TTK_BAND = RatioBand(0.80, 1.05) // style kill time as a share of melee's

    fun bucketFor(level: Int): Bucket? = DUNGEON_BUCKETS.firstOrNull { level in it.lo..it.hi }

    fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /** One style in one bucket: its median, and the dungeons that fall outside band +/- [DUNGEON_ENVELOPE]. */
    class BucketVerdict(val median: Double, val medianInBand: Boolean, val outliers: List<Pair<String, Double>>) {
        val passes get() = medianInBand && outliers.isEmpty()
    }

    /** The one rule both the test and the appendix apply: median inside [band], every dungeon inside the widened band. */
    fun judge(ratios: List<Pair<String, Double>>, band: RatioBand): BucketVerdict {
        val med = median(ratios.map { it.second })
        val envelope = band.widened(DUNGEON_ENVELOPE)
        return BucketVerdict(med, med in band, ratios.filter { it.second !in envelope })
    }
}
