package com.fantasyidler.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.xml.parsers.DocumentBuilderFactory

class BalanceReportTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun dungeon(level: Int, where: String, style: String, variant: String, ratio: Double, potions: String = "none") =
        SweepRow(SweepRow.DUNGEON, level, where, style, variant, potions, maxHit = 10 + level, dps = ratio * 10, ratioVsMelee = ratio, ttkMinutes = null)

    private fun endgame(section: String, where: String, tier: String, style: String, magic: String, ratio: Double, potions: String = "none") =
        SweepRow(section, 99, where, style, if (magic.isEmpty()) tier else "$tier:$magic@body", potions, 100, ratio * 50, ratio,
            if (section == SweepRow.BOSS) 2.0 / ratio else null)

    private fun rows(r: Double): List<SweepRow> {
        val out = mutableListOf<SweepRow>()
        for (p in listOf("none", "best")) {
            for (lvl in listOf(10, 40, 65, 90)) for (d in listOf("a", "b")) {
                out += dungeon(lvl, "$d$lvl", "melee", "", 1.0, p)
                out += dungeon(lvl, "$d$lvl", "ranged", "", r, p)
                out += dungeon(lvl, "$d$lvl", "magic", "runes", r, p)
                out += dungeon(lvl, "$d$lvl", "magic", "free", r - 0.1, p)
            }
            for (section in listOf(SweepRow.TOWER, SweepRow.BOSS)) for (tier in listOf("elder", "enchanted")) {
                out += endgame(section, "floor_1", tier, "melee", "", 1.0, p)
                out += endgame(section, "floor_1", tier, "ranged", "", r, p)
                out += endgame(section, "floor_1", tier, "magic", "runes", r, p)
                out += endgame(section, "floor_1", tier, "magic", "free", r - 0.1, p)
            }
        }
        for ((step, scale) in listOf("crafted:30" to 0.1, "elder" to 0.6, "enchanted" to 1.0)) for (style in listOf("melee", "ranged", "magic")) {
            out += SweepRow(SweepRow.LADDER, 99, step, style, step, "none", 50, 100 * scale, 1.0, null)
        }
        return out
    }

    @Test
    fun `write produces seven well formed charts and an appendix`() {
        BalanceReport.write(rows(0.7), rows(1.0), tmp.root)
        val charts = tmp.root.resolve("charts").listFiles().orEmpty().filter { it.extension == "svg" }
        assertEquals(7, charts.size)
        charts.forEach { f ->
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).documentElement
            assertEquals(f.name, "svg", root.tagName)
        }
        val appendix = tmp.root.resolve("APPENDIX.md").readText()
        listOf("Dungeon level buckets", "Per dungeon", "Tower tiers", "Bosses", "Gear ladder").forEach { assertTrue(it, it in appendix) }
    }

    @Test
    fun `appendix marks in band stages with a tick and out of band stages as a miss`() {
        BalanceReport.write(rows(0.7), rows(0.9), tmp.root)
        val appendix = tmp.root.resolve("APPENDIX.md").readText()
        // 0.9 is inside the L6-30 ranged band (0.80-0.95) but far below the 71-99 band (1.03-1.17).
        assertTrue(appendix.lines().any { it.startsWith("| L6-30 | Ranged") && it.contains("✓") })
        assertTrue(appendix.lines().any { it.startsWith("| L71-99 | Ranged") && it.contains("miss (") })
    }
}
