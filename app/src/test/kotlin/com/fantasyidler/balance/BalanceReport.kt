package com.fantasyidler.balance

import java.io.File
import java.util.Locale

/**
 * Builds the balance charts (SVG) and the appendix tables (Markdown) from sweep rows. Every number
 * in the output is formatted from [SweepRow]s, and every band and verdict comes from
 * [BalanceBands], the same constants and rule [CombatBalanceBandsTest] asserts.
 *
 * Output: `<outDir>/charts/<name>.svg` (7 charts) and `<outDir>/APPENDIX.md`.
 */
object BalanceReport {

    private enum class Kind(val label: String, val slot: Int) {
        MELEE("Melee", 0), RANGED("Ranged", 1), RUNES("Magic (runes)", 2), FREE("Magic (free runes)", 3)
    }

    private const val NONE = "none"
    private const val BEST = "best"
    private val POTION_MODES = listOf(NONE to "no potions", BEST to "best potions")
    private const val TOWER_TIERS = "elder,enchanted"

    fun write(before: List<SweepRow>, after: List<SweepRow>, outDir: File) {
        val charts = File(outDir, "charts").apply { mkdirs() }
        val range = curveRange(after)
        charts.resolve("curve-before.svg").writeText(curveChart(before, "Before: damage per second vs melee, by dungeon level", curveRange(before), widerNote = range))
        charts.resolve("curve-after.svg").writeText(curveChart(after, "After: damage per second vs melee, by dungeon level", range))
        charts.resolve("maxhit-by-level.svg").writeText(maxHitChart(after))
        charts.resolve("tower-tiers.svg").writeText(towerChart(before, after))
        charts.resolve("boss-ttk.svg").writeText(bossChart(after))
        charts.resolve("potions.svg").writeText(potionChart(after, range))
        charts.resolve("gear-ladder.svg").writeText(ladderChart(after))
        outDir.resolve("APPENDIX.md").writeText(appendix(before, after))
    }

    // ------------------------------------------------------------------ row helpers

    private fun f3(v: Double) = String.format(Locale.ROOT, "%.3f", v)
    private fun f2(v: Double) = String.format(Locale.ROOT, "%.2f", v)
    private fun f1(v: Double) = String.format(Locale.ROOT, "%.1f", v)
    private fun pct(v: Double) = String.format(Locale.ROOT, "%.0f%%", v * 100)

    /** One style's row in a group of rows from the same stage; magic splits into the paying and the free-rune row. */
    private fun kindOf(r: SweepRow): Kind? = when {
        r.style == "melee" -> Kind.MELEE
        r.style == "ranged" -> Kind.RANGED
        r.style == "magic" && r.variant.contains("free") -> Kind.FREE
        r.style == "magic" -> Kind.RUNES
        else -> null
    }

    /** Picks the first row per [Kind] from rows of one stage and potion mode, in file order (as the sweep's Stage does). */
    private fun primary(group: List<SweepRow>): Map<Kind, SweepRow> {
        val out = linkedMapOf<Kind, SweepRow>()
        for (r in group) kindOf(r)?.let { out.putIfAbsent(it, r) }
        return out
    }

    private fun dungeons(rows: List<SweepRow>, potions: String) =
        rows.filter { it.section == SweepRow.DUNGEON && it.potions == potions }

    private fun byKind(rows: List<SweepRow>) = rows.groupBy { kindOf(it) }.filterKeys { it != null }.mapKeys { it.key!! }

    /** Groups tower or boss rows by (stage, tier) for one potion mode. */
    private fun endgameGroups(rows: List<SweepRow>, section: String, potions: String): Map<Pair<String, String>, Map<Kind, SweepRow>> =
        rows.filter { it.section == section && it.potions == potions }
            .groupBy { it.where to it.tier }
            .mapValues { primary(it.value) }

    private fun bandFor(kind: Kind, row: BandRow): RatioBand? = when (kind) {
        Kind.RANGED -> row.ranged
        Kind.RUNES -> row.magicRunes
        Kind.FREE -> row.magicFree
        Kind.MELEE -> null
    }

    private fun medianByLevel(rows: List<SweepRow>, value: (SweepRow) -> Double): List<Pair<Double, Double>> =
        rows.groupBy { it.level }.toSortedMap().map { (lvl, rs) -> lvl.toDouble() to BalanceBands.median(rs.map(value)) }

    // ------------------------------------------------------------------ charts

    private fun targetBands(withEnvelope: Boolean): List<Band> {
        val buckets = BalanceBands.DUNGEON_BUCKETS
        val last = buckets.last()
        val env = BalanceBands.DUNGEON_ENVELOPE
        val out = mutableListOf<Band>()
        for (b in buckets) {
            val x0 = b.lo - 0.5; val x1 = b.hi + 0.5
            val paying = b.row.ranged // identical to magic (runes) in every bucket
            if (withEnvelope) out += Band(x0, x1, paying.lo - env, paying.hi + env, colorSlot = 0, faint = true)
            out += Band(x0, x1, paying.lo, paying.hi, label = if (b === last) "Target: ranged, magic (runes)" else "", colorSlot = 0)
            out += Band(x0, x1, b.row.magicFree.lo, b.row.magicFree.hi, label = if (b === last) "Target: magic (free runes)" else "", colorSlot = 3)
        }
        return out
    }

    private fun curveSeries(rows: List<SweepRow>, potions: String, dashed: Boolean = false, suffix: String = "", dots: Boolean = true): List<Series> {
        val groups = byKind(dungeons(rows, potions))
        return listOf(Kind.RANGED, Kind.RUNES, Kind.FREE).flatMap { k ->
            val rs = groups[k].orEmpty()
            if (rs.isEmpty()) return@flatMap emptyList()
            listOfNotNull(
                if (dots) Series("${k.label}, each dungeon", rs.map { it.level.toDouble() to it.ratioVsMelee }, colorSlot = k.slot, showLine = false, inLegend = false) else null,
                Series(k.label + suffix, medianByLevel(rs) { it.ratioVsMelee }, dashed = dashed, colorSlot = k.slot),
            )
        }
    }

    private val meleeLine = Series("Melee = 1.00", listOf(1.0 to 1.0, 99.0 to 1.0), colorSlot = 0)

    private fun curveRange(vararg sets: List<SweepRow>): Pair<Double, Double> {
        val all = sets.flatMap { rows -> POTION_MODES.flatMap { (p, _) -> dungeons(rows, p) }.filter { r -> r.style != "melee" } }.map { it.ratioVsMelee }
        return (Math.floor((all.min() - 0.05) * 10) / 10) to (Math.ceil((all.max() + 0.02) * 10) / 10)
    }

    private fun curveChart(rows: List<SweepRow>, title: String, range: Pair<Double, Double>, widerNote: Pair<Double, Double>? = null): String =
        SvgChart.line(
            title, "Dungeon level", "DPS as a share of melee DPS (1.00 = equal)",
            listOf(meleeLine) + curveSeries(rows, NONE), targetBands(withEnvelope = true),
            subtitle = "Each dot is one dungeon; each line joins the median of the dungeons at that level (dungeons of one level legitimately differ). " +
                "Ratio = style DPS / melee DPS, best gear obtainable at that level, no potions. " +
                "Shaded: target band; light tint: ±${f2(BalanceBands.DUNGEON_ENVELOPE)} a single dungeon may stray. Levels 1-5 only need to sit below melee." +
                (widerNote?.let { " Note: this chart's vertical axis is taller than the after chart's (up to ${f1(range.second)} vs ${f1(it.second)})." } ?: ""),
            yRange = range,
        )

    private fun maxHitChart(after: List<SweepRow>): String {
        val groups = byKind(dungeons(after, NONE))
        val series = Kind.values().mapNotNull { k ->
            groups[k]?.let { Series(k.label, medianByLevel(it) { r -> r.maxHit.toDouble() }, colorSlot = k.slot) }
        }
        return SvgChart.line(
            "After: max hit by dungeon level", "Dungeon level", "Max hit (damage per hit)", series,
            subtitle = "Each style in the best gear obtainable at that level, no potions; the line is the median across dungeons of that level.",
        )
    }

    private fun towerChart(before: List<SweepRow>, after: List<SweepRow>): String {
        val tierNames = mapOf("elder" to "Elder era", "enchanted" to "Fully enchanted")
        val styles = listOf(Kind.RANGED, Kind.RUNES, Kind.FREE)
        val cells = styles.flatMap { k -> TOWER_TIERS.split(",").map { k to it } }
        fun series(name: String, rows: List<SweepRow>, slot: Int) = Series(name, cells.mapIndexedNotNull { i, (k, tier) ->
            val ratios = endgameGroups(rows, SweepRow.TOWER, NONE).filterKeys { it.second == tier }.values.mapNotNull { it[k]?.ratioVsMelee }
            if (ratios.isEmpty()) null else i.toDouble() to BalanceBands.median(ratios) * 100
        }, colorSlot = slot)
        val late = BalanceBands.LATE
        return SvgChart.groupedBars(
            "Tower: DPS as a share of melee, before and after", "DPS as % of melee",
            cells.map { (k, t) -> "${k.label}\n${tierNames.getValue(t)}" },
            listOf(series("Before", before, 4), series("After", after, 1)),
            refLine = 100.0, refLabel = "melee = 100%",
            subtitle = "Median over Tower floors 1, 100, 250, 500 and 1000, no potions. Target: ${pct(late.ranged.lo)}-${pct(late.ranged.hi)} for ranged and magic (runes), " +
                "${pct(late.magicFree.lo)}-${pct(late.magicFree.hi)} for magic (free runes).",
        )
    }

    private fun bossChart(after: List<SweepRow>): String {
        val groups = endgameGroups(after, SweepRow.BOSS, NONE).filterKeys { it.second == "enchanted" }
        val bosses = groups.keys.map { it.first }.sorted()
        fun series(k: Kind) = Series(k.label, bosses.mapIndexedNotNull { i, b ->
            val g = groups[b to "enchanted"] ?: return@mapIndexedNotNull null
            val r = g[k]?.ttkMinutes ?: return@mapIndexedNotNull null
            i.toDouble() to r / g.getValue(Kind.MELEE).ttkMinutes!! * 100
        }, colorSlot = k.slot)
        val band = BalanceBands.BOSS_TTK_BAND
        return SvgChart.groupedBars(
            "After: solo boss kill time vs melee (fully enchanted)", "Kill time as % of melee's (lower = faster)",
            bosses.map { it.replace('_', ' ') }, listOf(series(Kind.RANGED), series(Kind.RUNES)),
            refLine = 100.0, refLabel = "melee = 100%", refBand = band.lo * 100 to band.hi * 100,
            subtitle = "Shaded: target ${pct(band.lo)}-${pct(band.hi)} of melee's solo kill time. Minutes per boss are in the appendix.",
        )
    }

    private fun potionChart(after: List<SweepRow>, range: Pair<Double, Double>): String {
        val series = listOf(meleeLine) + curveSeries(after, NONE, dots = false, suffix = "") +
            curveSeries(after, BEST, dashed = true, suffix = " + potions", dots = false)
        return SvgChart.line(
            "After: the ratios hold with potions", "Dungeon level", "DPS as a share of melee DPS (1.00 = equal)",
            series, targetBands(withEnvelope = false),
            subtitle = "Solid: no potions. Dashed: every style, melee included, drinks its best potion at that level. Lines are the median across dungeons of each level.",
            yRange = range,
        )
    }

    private fun ladderChart(after: List<SweepRow>): String {
        val rows = after.filter { it.section == SweepRow.LADDER }
        val steps = rows.map { it.where }.distinct()
        val labels = steps.map { s ->
            when {
                s.startsWith("crafted:") -> "Best gear\nat level ${s.substringAfter(":")}"
                s == "elder" -> "Elder set\n(unenchanted)"
                s == "enchanted" -> "Enchanted\ncrafted"
                else -> s
            }
        }
        val kinds = listOf(Kind.MELEE, Kind.RANGED, Kind.RUNES)
        val series = kinds.map { k ->
            Series(k.label, steps.mapIndexedNotNull { i, s ->
                rows.firstOrNull { it.where == s && kindOf(it) == k }?.let { i.toDouble() to it.dps }
            }, colorSlot = k.slot)
        }
        val verdict = kinds.map { k ->
            val e = rows.first { it.where == "enchanted" && kindOf(it) == k }.dps
            val el = rows.first { it.where == "elder" && kindOf(it) == k }.dps
            "${k.label.lowercase()} ${if (e > el) "passes" else "does NOT pass"} Elder (${f1(e)} vs ${f1(el)} DPS)"
        }
        return SvgChart.groupedBars(
            "After: gear ladder at level 99", "Damage per second", labels, series,
            subtitle = "A level 99 player vs Tower floor 250 enemies, no potions. Enchanted crafted gear: " + verdict.joinToString("; ") + ".",
        )
    }

    // ------------------------------------------------------------------ appendix

    private fun table(header: List<String>, body: List<List<String>>): String =
        (listOf(header, header.map { "---" }) + body).joinToString("\n") { "| " + it.joinToString(" | ") + " |" } + "\n"

    private fun ok(inBand: Boolean, detail: String) = if (inBand) "✓" else "miss ($detail)"

    private fun appendix(before: List<SweepRow>, after: List<SweepRow>): String {
        val sb = StringBuilder()
        sb.append("# Combat balance appendix\n\n")
        sb.append("Generated by `CombatBalanceSweep` (`BALANCE_SWEEP=1 ./gradlew testDebugUnitTest --tests '*CombatBalanceSweep*'`). ")
        sb.append("Every number is formatted from the sweep's rows; bands and the ✓/miss rule are the ones `CombatBalanceBandsTest` asserts. ")
        sb.append("A ratio is a style's expected DPS divided by melee's at the same stage (spawn-weighted); 1.000 = equal to melee. ")
        sb.append("\"Before\" is `docs/combat-balance/baseline/*.csv`, \"after\" is the current code. ")
        sb.append("Magic is shown twice, as the sweep models it: paying runes, and free runes (a staff that supplies the spell's runes).\n\n")
        sb.append(bucketSection(before, after))
        sb.append(dungeonSection(before, after))
        sb.append(towerSection(before, after))
        sb.append(bossSection(before, after))
        sb.append(ladderSection(after))
        return sb.toString()
    }

    private val STYLES = listOf(Kind.RANGED, Kind.RUNES, Kind.FREE)

    private fun bucketSection(before: List<SweepRow>, after: List<SweepRow>): String {
        val env = BalanceBands.DUNGEON_ENVELOPE
        val body = mutableListOf<List<String>>()
        for (bucket in BalanceBands.DUNGEON_BUCKETS) for (k in STYLES) {
            val band = bandFor(k, bucket.row)!!
            fun medianOf(rows: List<SweepRow>, potions: String): Double? =
                dungeons(rows, potions).filter { kindOf(it) == k && it.level in bucket.lo..bucket.hi }
                    .map { it.ratioVsMelee }.takeIf { it.isNotEmpty() }?.let(BalanceBands::median)
            fun verdict(potions: String): String {
                val rs = dungeons(after, potions).filter { kindOf(it) == k && it.level in bucket.lo..bucket.hi }
                if (rs.isEmpty()) return "n/a"
                val v = BalanceBands.judge(rs.map { "${it.where} (L${it.level})" to it.ratioVsMelee }, band)
                val problems = listOfNotNull(
                    if (!v.medianInBand) "median ${f3(v.median)}" else null,
                    v.outliers.takeIf { it.isNotEmpty() }?.let { o -> o.joinToString(", ") { (w, r) -> "$w ${f3(r)}" } + " beyond ±${f2(env)}" },
                )
                return ok(problems.isEmpty(), problems.joinToString("; "))
            }
            body += listOf(bucket.label, k.label, band.toString(),
                medianOf(before, NONE)?.let(::f3) ?: "n/a", medianOf(after, NONE)?.let(::f3) ?: "n/a", verdict(NONE),
                medianOf(after, BEST)?.let(::f3) ?: "n/a", verdict(BEST))
        }
        return "## Dungeon level buckets: median ratio vs band\n\n" +
            "The band test passes a bucket when the style's median ratio across the bucket's dungeons is inside the band **and** every single dungeon is inside the band ±${f2(env)}.\n\n" +
            table(listOf("Levels", "Style", "Band", "Before median", "After median (no potions)", "No potions", "After median (best potions)", "Best potions"), body) + "\n"
    }

    private fun dungeonSection(before: List<SweepRow>, after: List<SweepRow>): String {
        val env = BalanceBands.DUNGEON_ENVELOPE
        val names = dungeons(after, NONE).filter { it.style == "melee" }.sortedWith(compareBy({ it.level }, { it.where })).map { it.where to it.level }
        // A dungeon can be listed at two levels (abyssal_depths at 85 and 99), so match on both.
        fun ratio(rows: List<SweepRow>, potions: String, where: String, level: Int, k: Kind) =
            dungeons(rows, potions).firstOrNull { it.where == where && it.level == level && kindOf(it) == k }?.ratioVsMelee
        val body = names.map { (where, level) ->
            val bucket = BalanceBands.bucketFor(level)
            val misses = mutableListOf<String>()
            if (bucket != null) for ((potions, label) in POTION_MODES) for (k in STYLES) {
                val r = ratio(after, potions, where, level, k) ?: continue
                if (r !in bandFor(k, bucket.row)!!.widened(env)) misses += "${k.label} ${f3(r)} ($label)"
            }
            val cells = STYLES.flatMap { k -> listOf(ratio(before, NONE, where, level, k), ratio(after, NONE, where, level, k)).map { it?.let(::f3) ?: "n/a" } }
            listOf(level.toString(), where) + cells + (if (bucket == null) "no band (L1-${BalanceBands.EARLY_LEVELS_MAX})" else ok(misses.isEmpty(), misses.joinToString("; ")))
        }
        return "## Per dungeon, before and after (no potions)\n\n" +
            "✓ = this dungeon is inside its bucket band ±${f2(env)} for every style, with and without potions.\n\n" +
            table(listOf("Level", "Dungeon") + STYLES.flatMap { listOf("${it.label} before", "${it.label} after") } + "Envelope check", body) + "\n"
    }

    private fun towerSection(before: List<SweepRow>, after: List<SweepRow>): String {
        val late = BalanceBands.LATE
        val b = endgameGroups(before, SweepRow.TOWER, NONE)
        val a = POTION_MODES.associate { (p, _) -> p to endgameGroups(after, SweepRow.TOWER, p) }
        val keys = a.getValue(NONE).keys.filter { it.second in TOWER_TIERS.split(",") }
            .sortedWith(compareBy({ it.first.substringAfter("_").toIntOrNull() ?: 0 }, { it.second }))
        val body = keys.flatMap { key ->
            STYLES.mapNotNull { k ->
                val band = bandFor(k, late)!!
                val r0 = a.getValue(NONE)[key]?.get(k)?.ratioVsMelee ?: return@mapNotNull null
                val r1 = a.getValue(BEST)[key]?.get(k)?.ratioVsMelee
                listOf(key.first.replace('_', ' '), key.second, k.label, band.toString(),
                    b[key]?.get(k)?.ratioVsMelee?.let(::f3) ?: "n/a", f3(r0), ok(r0 in band, f3(r0)),
                    r1?.let(::f3) ?: "n/a", r1?.let { ok(it in band, f3(it)) } ?: "n/a")
            }
        }
        return "## Tower tiers\n\nElder era and fully enchanted gear, per floor. Tower stages are checked one by one against the late band " +
            "(${late.ranged} for ranged and magic (runes), ${late.magicFree} for magic (free runes)).\n\n" +
            table(listOf("Floor", "Tier", "Style", "Band", "Before", "After (no potions)", "No potions", "After (best potions)", "Best potions"), body) + "\n"
    }

    private fun bossSection(before: List<SweepRow>, after: List<SweepRow>): String {
        val band = BalanceBands.BOSS_TTK_BAND
        val b = endgameGroups(before, SweepRow.BOSS, NONE)
        val a = POTION_MODES.associate { (p, _) -> p to endgameGroups(after, SweepRow.BOSS, p) }
        fun ttkRatio(g: Map<Kind, SweepRow>?, k: Kind): Double? {
            val own = g?.get(k)?.ttkMinutes ?: return null
            return own / (g[Kind.MELEE]?.ttkMinutes ?: return null)
        }
        val keys = a.getValue(NONE).keys.sortedWith(compareBy({ it.first }, { it.second }))
        val body = keys.flatMap { key ->
            listOf(Kind.RANGED, Kind.RUNES).mapNotNull { k ->
                val g0 = a.getValue(NONE)[key]
                val r0 = ttkRatio(g0, k) ?: return@mapNotNull null
                val r1 = ttkRatio(a.getValue(BEST)[key], k)
                listOf(key.first.replace('_', ' '), key.second, k.label,
                    f2(g0!!.getValue(Kind.MELEE).ttkMinutes!!), f2(g0.getValue(k).ttkMinutes!!),
                    ttkRatio(b[key], k)?.let(::f3) ?: "n/a", f3(r0), ok(r0 in band, f3(r0)),
                    r1?.let(::f3) ?: "n/a", r1?.let { ok(it in band, f3(it)) } ?: "n/a")
            }
        }
        return "## Bosses: solo kill time\n\nKill time as a share of melee's (lower = faster); target ${band}. Minutes are for the no-potions run.\n\n" +
            table(listOf("Boss", "Tier", "Style", "Melee min", "Style min", "Before ratio", "After ratio (no potions)", "No potions", "After ratio (best potions)", "Best potions"), body) + "\n"
    }

    private fun ladderSection(after: List<SweepRow>): String {
        val rows = after.filter { it.section == SweepRow.LADDER }
        val steps = rows.map { it.where }.distinct()
        val kinds = listOf(Kind.MELEE, Kind.RANGED, Kind.RUNES)
        val body = steps.map { s ->
            listOf(s.replace("crafted:", "best gear at level ")) + kinds.map { k -> rows.firstOrNull { it.where == s && kindOf(it) == k }?.let { f1(it.dps) } ?: "n/a" }
        }
        return "## Gear ladder (level 99, Tower floor 250, no potions)\n\nDamage per second.\n\n" +
            table(listOf("Gear") + kinds.map { it.label }, body) + "\n"
    }
}
