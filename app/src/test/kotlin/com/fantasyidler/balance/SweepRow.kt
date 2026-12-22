package com.fantasyidler.balance

import java.io.File
import java.util.Locale

/**
 * One line of the sweep: a loadout's numbers at one stage. [section] is "dungeon", "tower",
 * "boss" or "ladder"; [potions] is "none" or "best". [ratioVsMelee] and [dps] keep the precision the
 * CSV prints (two and three decimals) so rows read back from a CSV equal rows built in memory.
 * [weapon] and [ammoOrSpell] only feed the CSV columns of the same name.
 */
data class SweepRow(
    val section: String,
    val level: Int,
    val where: String,
    val style: String,
    val variant: String,
    val potions: String,
    val maxHit: Int,
    val dps: Double,
    val ratioVsMelee: Double,
    val ttkMinutes: Double?,
    val weapon: String = "",
    val ammoOrSpell: String = "",
) {
    /** The tier of an endgame variant: `elder:runes@celestial_robe_top` -> `elder`. */
    val tier: String get() = variant.substringBefore(":").substringBefore("@")

    /** Magic only: true for the rune-paying row, false for free runes. */
    val paysRunes: Boolean get() = style == "magic" && !variant.contains("free")

    companion object {
        const val DUNGEON = "dungeon"
        const val TOWER = "tower"
        const val BOSS = "boss"
        const val LADDER = "ladder"

        private const val STAGE_HEADER = "level,where,style,variant,weapon,ammo_or_spell,max_hit,dps,ratio_vs_melee"

        fun csvHeader(section: String) = when (section) {
            BOSS -> "$STAGE_HEADER,ttk_min,potions"
            else -> "$STAGE_HEADER,potions"
        }

        /** Byte-for-byte the line the sweep has always written. */
        fun toCsvLine(r: SweepRow): String {
            val head = listOf(r.level, r.where, r.style, r.variant, r.weapon, r.ammoOrSpell, r.maxHit,
                String.format(Locale.ROOT, "%.2f", r.dps), String.format(Locale.ROOT, "%.3f", r.ratioVsMelee))
            val tail = if (r.section == BOSS) listOf(String.format(Locale.ROOT, "%.2f", r.ttkMinutes!!), r.potions) else listOf(r.potions)
            return (head + tail).joinToString(",")
        }

        fun toCsv(section: String, rows: List<SweepRow>): String =
            (listOf(csvHeader(section)) + rows.map(::toCsvLine)).joinToString("\n", postfix = "\n")

        /** Reads a sweep CSV (e.g. the committed baseline) back into rows. */
        fun readCsv(section: String, file: File): List<SweepRow> = file.readLines().drop(1).filter { it.isNotBlank() }.map { line ->
            val c = line.split(",")
            SweepRow(
                section = section, level = c[0].toInt(), where = c[1], style = c[2], variant = c[3],
                potions = c.last(), maxHit = c[6].toInt(), dps = c[7].toDouble(), ratioVsMelee = c[8].toDouble(),
                ttkMinutes = if (section == BOSS) c[9].toDouble() else null, weapon = c[4], ammoOrSpell = c[5],
            )
        }
    }
}
