package com.fantasyidler.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

class SvgChartTest {

    private val width = 900
    private val height = 480

    private val ranged = Series("Ranged", listOf(1.0 to 0.5, 50.0 to 0.9, 99.0 to 1.1), colorSlot = 1)
    private val magic = Series("Magic", listOf(1.0 to 0.6, 50.0 to 0.85, 99.0 to 1.05), colorSlot = 2, dashed = true)
    private val band = Band(6.0, 30.0, 0.8, 0.95, label = "target")

    private fun chart(series: List<Series> = listOf(ranged, magic), bands: List<Band> = listOf(band)) =
        SvgChart.line("Curve title", "Dungeon level", "Ratio vs melee", series, bands, width, height, subtitle = "a subtitle")

    private fun parse(svg: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8))).documentElement

    private fun Element.all(tag: String): List<Element> =
        (0 until getElementsByTagName(tag).length).map { getElementsByTagName(tag).item(it) as Element }

    @Test
    fun `line chart is well formed svg`() {
        assertEquals("svg", parse(chart()).tagName)
    }

    @Test
    fun `one path per series`() {
        val root = parse(chart())
        assertEquals(2, root.all("path").count { it.getAttribute("class") == "data-line" })
    }

    @Test
    fun `marker only series draws points and no path`() {
        val dots = Series("Each dungeon", listOf(5.0 to 0.7, 5.0 to 0.9), colorSlot = 1, showLine = false, inLegend = false)
        val root = parse(chart(listOf(dots, ranged)))
        assertEquals(1, root.all("path").count { it.getAttribute("class") == "data-line" })
        assertEquals(2, root.all("circle").count { it.getAttribute("class") == "dot" })
    }

    @Test
    fun `band renders as a rect`() {
        assertEquals(1, parse(chart()).all("rect").count { it.getAttribute("class").startsWith("band") })
        assertEquals(0, parse(chart(bands = emptyList())).all("rect").count { it.getAttribute("class").startsWith("band") })
    }

    @Test
    fun `axis labels and title present`() {
        val text = parse(chart()).all("text").joinToString("|") { it.textContent }
        listOf("Curve title", "Dungeon level", "Ratio vs melee", "a subtitle").forEach {
            assertTrue("missing '$it' in $text", it in text)
        }
    }

    @Test
    fun `points, lines and rects stay inside the canvas`() {
        val root = parse(chart())
        val xs = mutableListOf<Double>()
        val ys = mutableListOf<Double>()
        root.all("circle").forEach { xs += it.getAttribute("cx").toDouble(); ys += it.getAttribute("cy").toDouble() }
        root.all("path").filter { it.getAttribute("class") == "data-line" }.forEach { p ->
            val points = Regex("[ML](-?[\\d.]+),(-?[\\d.]+)").findAll(p.getAttribute("d")).toList()
            assertTrue("no points parsed from ${p.getAttribute("d")}", points.size > 1)
            points.forEach { m -> xs += m.groupValues[1].toDouble(); ys += m.groupValues[2].toDouble() }
        }
        root.all("rect").forEach { r ->
            val x = r.getAttribute("x").toDouble(); val y = r.getAttribute("y").toDouble()
            xs += listOf(x, x + r.getAttribute("width").toDouble())
            ys += listOf(y, y + r.getAttribute("height").toDouble())
        }
        assertTrue(xs.isNotEmpty() && ys.isNotEmpty())
        assertTrue("x outside canvas: ${xs.filter { it !in 0.0..width.toDouble() }}", xs.all { it in 0.0..width.toDouble() })
        assertTrue("y outside canvas: ${ys.filter { it !in 0.0..height.toDouble() }}", ys.all { it in 0.0..height.toDouble() })
    }

    @Test
    fun `grouped bars are well formed with one rect per value and a reference line`() {
        val svg = SvgChart.groupedBars(
            "Bars", "Percent", listOf("A", "B\nsecond line"),
            listOf(Series("Before", listOf(0.0 to 80.0, 1.0 to 90.0), colorSlot = 0), Series("After", listOf(0.0 to 100.0, 1.0 to 110.0), colorSlot = 1)),
            refLine = 100.0, subtitle = "sub",
        )
        val root = parse(svg)
        assertEquals(4, root.all("rect").count { it.getAttribute("class") == "bar" })
        assertEquals(1, root.all("line").count { it.getAttribute("class") == "ref" })
        assertTrue(root.all("rect").filter { it.nodeType == Node.ELEMENT_NODE }.all { it.getAttribute("x").toDouble() in 0.0..900.0 })
    }
}
