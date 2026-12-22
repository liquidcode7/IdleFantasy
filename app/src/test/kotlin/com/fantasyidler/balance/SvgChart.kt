package com.fantasyidler.balance

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * One data series. [colorSlot] picks a hue from the fixed palette (see [SvgChart]): 0 neutral grey
 * (melee, the yardstick), 1 blue, 2 orange, 3 aqua, 4 light grey. A marker-only series
 * ([showLine] = false) draws one dot per point; [inLegend] = false keeps helper series (such as
 * the per-dungeon dots behind a median line) out of the legend and the end labels.
 */
data class Series(
    val name: String,
    val points: List<Pair<Double, Double>>,
    val dashed: Boolean = false,
    val colorSlot: Int = 0,
    val showLine: Boolean = true,
    val inLegend: Boolean = true,
)

/** A shaded rectangle in data coordinates; [faint] draws the lighter "envelope" tint. */
data class Band(
    val xFrom: Double,
    val xTo: Double,
    val yLow: Double,
    val yHigh: Double,
    val label: String = "",
    val colorSlot: Int = 0,
    val faint: Boolean = false,
)

/**
 * Dependency-free SVG writer for the balance report. Colors follow the dataviz skill: a fixed
 * categorical order (blue, orange, aqua; melee in neutral grey), validated in light and dark, with
 * the dark values swapped in by a `prefers-color-scheme` media query inside the SVG itself, so a
 * chart embedded with `<img>` follows the reader's theme. Every series is also named by a legend
 * and a direct end label, so identity never rests on color alone.
 */
object SvgChart {

    private const val LEFT = 66.0
    private const val RIGHT = 200.0
    private const val SUBTITLE_CHARS = 118
    private const val LEGEND_ROW = 20.0
    private const val BOTTOM = 62.0
    private const val FONT = "system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif"

    private val STYLE = """
        |.bg{fill:#ffffff}.tx{fill:#191919}.tx2{fill:#666666}.grid{stroke:#e6e6e6;stroke-width:1}.axis{stroke:#9a9a9a;stroke-width:1}
        |.ref{stroke:#191919;stroke-width:1.5;stroke-dasharray:2 4}
        |.k0{color:#666666}.k1{color:#257de0}.k2{color:#f47230}.k3{color:#00b894}.k4{color:#b5b5b5}
        |@media (prefers-color-scheme: dark){
        |.bg{fill:#191919}.tx{fill:#efefef}.tx2{fill:#9c9c9c}.grid{stroke:#2d2d2d}.axis{stroke:#6a6a6a}.ref{stroke:#efefef}
        |.k0{color:#9c9c9c}.k1{color:#338ced}.k2{color:#e76624}.k3{color:#00a888}.k4{color:#5a5a5a}}
    """.trimMargin()

    // ------------------------------------------------------------------ line chart

    fun line(
        title: String,
        xLabel: String,
        yLabel: String,
        series: List<Series>,
        bands: List<Band> = emptyList(),
        width: Int = 900,
        height: Int = 480,
        subtitle: String = "",
        yRange: Pair<Double, Double>? = null,
    ): String {
        val legendTexts = series.filter { it.inLegend }.map { it.name } + bands.filter { it.label.isNotEmpty() && !it.faint }.map { it.label }
        val plot = Plot(LEFT, headHeight(subtitle, legendTexts, width), width - RIGHT, height - BOTTOM)
        val xs = series.flatMap { s -> s.points.map { it.first } } + bands.flatMap { listOf(it.xFrom, it.xTo) }
        val ys = series.flatMap { s -> s.points.map { it.second } } + bands.flatMap { listOf(it.yLow, it.yHigh) }
        val xAxis = niceAxis(xs.minOrNull() ?: 0.0, xs.maxOrNull() ?: 1.0, 8, includeZero = false)
        val yAxis = niceAxis(yRange?.first ?: ys.minOrNull() ?: 0.0, yRange?.second ?: ys.maxOrNull() ?: 1.0, 6, includeZero = false)
        fun px(x: Double) = plot.left + (x - xAxis.min) / (xAxis.max - xAxis.min) * plot.width
        fun py(y: Double) = plot.bottom - (y - yAxis.min) / (yAxis.max - yAxis.min) * plot.height

        val sb = Svg(width, height, title)
        sb.header(title, subtitle)
        yAxis.ticks.forEach { t ->
            sb += """<line class="grid" x1="${n(plot.left)}" x2="${n(plot.right)}" y1="${n(py(t))}" y2="${n(py(t))}"/>"""
            sb += """<text class="tx2" x="${n(plot.left - 8)}" y="${n(py(t) + 4)}" text-anchor="end" font-size="12">${esc(tick(t, yAxis.step))}</text>"""
        }
        xAxis.ticks.forEach { t ->
            sb += """<line class="axis" x1="${n(px(t))}" x2="${n(px(t))}" y1="${n(plot.bottom)}" y2="${n(plot.bottom + 4)}"/>"""
            sb += """<text class="tx2" x="${n(px(t))}" y="${n(plot.bottom + 18)}" text-anchor="middle" font-size="12">${esc(tick(t, xAxis.step))}</text>"""
        }
        sb += """<line class="axis" x1="${n(plot.left)}" x2="${n(plot.right)}" y1="${n(plot.bottom)}" y2="${n(plot.bottom)}"/>"""
        sb += """<text class="tx2" x="${n((plot.left + plot.right) / 2)}" y="${n(plot.bottom + 40)}" text-anchor="middle" font-size="13">${esc(xLabel)}</text>"""
        sb += yAxisTitle(yLabel, plot)

        // Faint (envelope) bands go underneath the solid ones.
        for (b in bands.sortedByDescending { it.faint }) {
            val x0 = px(max(b.xFrom, xAxis.min)); val x1 = px(min(b.xTo, xAxis.max))
            val y0 = py(min(b.yHigh, yAxis.max)); val y1 = py(max(b.yLow, yAxis.min))
            sb += """<g class="k${b.colorSlot}"><rect class="${if (b.faint) "band-faint" else "band"}" x="${n(x0)}" y="${n(y0)}" width="${n(x1 - x0)}" height="${n(y1 - y0)}" fill="currentColor" fill-opacity="${if (b.faint) "0.07" else "0.2"}"><title>${esc(b.label)}</title></rect></g>"""
        }
        for (s in series) {
            val pts = s.points.sortedBy { it.first }
            sb += """<g class="k${s.colorSlot}">"""
            if (s.showLine && pts.size > 1) {
                val d = pts.mapIndexed { i, p -> "${if (i == 0) "M" else "L"}${n(px(p.first))},${n(py(p.second))}" }.joinToString(" ")
                val dash = if (s.dashed) """ stroke-dasharray="7 5"""" else ""
                sb += """<path class="data-line" d="$d" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linejoin="round" stroke-linecap="round"$dash><title>${esc(s.name)}</title></path>"""
            }
            if (!s.showLine) {
                pts.forEach { p ->
                    sb += """<circle class="dot" cx="${n(px(p.first))}" cy="${n(py(p.second))}" r="3.2" fill="currentColor" fill-opacity="0.55"><title>${esc(s.name)}: ${esc(tick(p.first, xAxis.step))}, ${esc("%.3f".format(Locale.ROOT, p.second))}</title></circle>"""
                }
            }
            sb += "</g>"
        }
        // Direct labels at the line ends (and band labels), nudged apart so they never overlap.
        val labels = series.filter { it.inLegend && it.points.isNotEmpty() }.map { s ->
            val last = s.points.maxByOrNull { it.first }!!
            Label(s.name, py(last.second), s.colorSlot, strong = true)
        }
        spread(labels, plot.top + 6, plot.bottom - 2).forEach { (label, y) ->
            val cls = if (label.strong) "tx" else "tx2"
            sb += """<text class="$cls" x="${n(plot.right + 8)}" y="${n(y + 4)}" font-size="12"${if (label.strong) """ font-weight="600"""" else ""}>${esc(label.text)}</text>"""
        }
        sb.legend(series.filter { it.inLegend }, bands.filter { it.label.isNotEmpty() && !it.faint }, plot, subtitle, width)
        return sb.finish()
    }

    // ------------------------------------------------------------------ grouped bars

    /**
     * Grouped bars. Each series' points are (group index, value). A `\n` in a group name starts a
     * second label line. [refLine] draws a dashed reference; [refBand] shades a target range.
     */
    fun groupedBars(
        title: String,
        yLabel: String,
        groups: List<String>,
        series: List<Series>,
        refLine: Double? = null,
        subtitle: String = "",
        refBand: Pair<Double, Double>? = null,
        refLabel: String = "",
        width: Int = 900,
        height: Int = 480,
    ): String {
        val rotate = groups.size > 8
        val bottomPad = if (rotate) 118.0 else BOTTOM + 16
        val plot = Plot(LEFT, headHeight(subtitle, series.filter { it.inLegend }.map { it.name }, width), width - 24.0, height - bottomPad)
        val top = (series.flatMap { s -> s.points.map { it.second } } + listOfNotNull(refLine, refBand?.second)).maxOrNull() ?: 1.0
        val yAxis = niceAxis(0.0, top, 6, includeZero = true)
        fun py(y: Double) = plot.bottom - (y - yAxis.min) / (yAxis.max - yAxis.min) * plot.height

        val sb = Svg(width, height, title)
        sb.header(title, subtitle)
        yAxis.ticks.forEach { t ->
            sb += """<line class="grid" x1="${n(plot.left)}" x2="${n(plot.right)}" y1="${n(py(t))}" y2="${n(py(t))}"/>"""
            sb += """<text class="tx2" x="${n(plot.left - 8)}" y="${n(py(t) + 4)}" text-anchor="end" font-size="12">${esc(tick(t, yAxis.step))}</text>"""
        }
        sb += yAxisTitle(yLabel, plot)
        refBand?.let { (lo, hi) ->
            sb += """<g class="k3"><rect class="band" x="${n(plot.left)}" y="${n(py(hi))}" width="${n(plot.width)}" height="${n(py(lo) - py(hi))}" fill="currentColor" fill-opacity="0.18"><title>${esc(refLabel.ifEmpty { "target band" })}</title></rect></g>"""
        }
        val groupW = plot.width / groups.size
        val barW = min(34.0, groupW * 0.8 / max(series.size, 1))
        val clusterW = barW * series.size
        series.forEachIndexed { si, s ->
            sb += """<g class="k${s.colorSlot}">"""
            s.points.forEach { (g, v) ->
                val x = plot.left + groupW * g + (groupW - clusterW) / 2 + barW * si
                val y = py(v)
                sb += """<rect class="bar" x="${n(x)}" y="${n(y)}" width="${n(barW)}" height="${n(plot.bottom - y)}" rx="2" fill="currentColor" stroke-width="1"><title>${esc(s.name)} · ${esc(groups[g.toInt()].replace("\n", " "))}: ${esc("%.2f".format(Locale.ROOT, v))}</title></rect>"""
            }
            sb += "</g>"
        }
        refLine?.let {
            sb += """<line class="ref" x1="${n(plot.left)}" x2="${n(plot.right)}" y1="${n(py(it))}" y2="${n(py(it))}"/>"""
            if (refLabel.isNotEmpty()) sb += """<text class="tx2" x="${n(plot.right - 4)}" y="${n(py(it) - 5)}" text-anchor="end" font-size="12">${esc(refLabel)}</text>"""
        }
        sb += """<line class="axis" x1="${n(plot.left)}" x2="${n(plot.right)}" y1="${n(plot.bottom)}" y2="${n(plot.bottom)}"/>"""
        groups.forEachIndexed { g, name ->
            val cx = plot.left + groupW * (g + 0.5)
            if (rotate) {
                sb += """<text class="tx2" transform="translate(${n(cx + 4)},${n(plot.bottom + 12)}) rotate(-40)" text-anchor="end" font-size="12">${esc(name.replace("\n", " "))}</text>"""
            } else {
                name.split("\n").forEachIndexed { i, line ->
                    sb += """<text class="tx2" x="${n(cx)}" y="${n(plot.bottom + 18 + i * 15)}" text-anchor="middle" font-size="12">${esc(line)}</text>"""
                }
            }
        }
        sb.legend(series.filter { it.inLegend }, emptyList(), plot, subtitle, width)
        return sb.finish()
    }

    // ------------------------------------------------------------------ internals

    private fun legendWidth(text: String) = 30 + text.length * 6.6 + 18

    /** Baseline of the first legend row: below the title and however many subtitle lines there are. */
    private fun legendTop(subtitle: String) = 48.0 + wrap(subtitle, SUBTITLE_CHARS).size * 15 + 12

    /** Where the plot starts: below the title, subtitle and every legend row. */
    private fun headHeight(subtitle: String, legendTexts: List<String>, width: Int): Double {
        var rows = 1
        var x = LEFT
        for (t in legendTexts) {
            val w = legendWidth(t)
            if (x > LEFT && x + w > width - 24) { rows++; x = LEFT }
            x += w
        }
        return legendTop(subtitle) + (rows - 1) * LEGEND_ROW + 22
    }

    private class Plot(val left: Double, val top: Double, val right: Double, val bottom: Double) {
        val width get() = right - left
        val height get() = bottom - top
    }

    private class Label(val text: String, val y: Double, val slot: Int, val strong: Boolean)

    private class Axis(val min: Double, val max: Double, val step: Double, val ticks: List<Double>)

    private class Svg(val width: Int, val height: Int, val title: String) {
        private val body = StringBuilder()
        operator fun plusAssign(s: String) { body.append(s).append('\n') }

        fun header(title: String, subtitle: String) {
            this += """<text class="tx" x="$LEFT" y="28" font-size="17" font-weight="600">${esc(title)}</text>"""
            wrap(subtitle, SUBTITLE_CHARS).forEachIndexed { i, line ->
                this += """<text class="tx2" x="$LEFT" y="${48 + i * 15}" font-size="12">${esc(line)}</text>"""
            }
        }

        /** Legend rows under the subtitle, wrapping when a row is full; dashed series get a dashed swatch. */
        fun legend(series: List<Series>, bands: List<Band>, plot: Plot, subtitle: String, width: Int) {
            val top = legendTop(subtitle)
            var x = plot.left
            var y = top
            fun entry(text: String, swatch: (Double, Double) -> String) {
                val w = legendWidth(text)
                if (x > plot.left && x + w > width - 24) { x = plot.left; y += LEGEND_ROW }
                this += swatch(x, y)
                this += """<text class="tx" x="${n(x + 30)}" y="${n(y + 4)}" font-size="12">${esc(text)}</text>"""
                x += w
            }
            for (s in series) {
                val dash = if (s.dashed) """ stroke-dasharray="6 4"""" else ""
                entry(s.name) { sx, sy ->
                    if (s.showLine) """<g class="k${s.colorSlot}"><line x1="${n(sx)}" x2="${n(sx + 22)}" y1="${n(sy)}" y2="${n(sy)}" stroke="currentColor" stroke-width="2.5"$dash/></g>"""
                    else """<g class="k${s.colorSlot}"><circle cx="${n(sx + 11)}" cy="${n(sy)}" r="3.5" fill="currentColor"/></g>"""
                }
            }
            for (b in bands) entry(b.label) { sx, sy ->
                """<g class="k${b.colorSlot}"><rect x="${n(sx)}" y="${n(sy - 6)}" width="22" height="12" fill="currentColor" fill-opacity="0.3"/></g>"""
            }
        }

        fun finish(): String =
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $width $height" width="$width" height="$height" font-family="$FONT" role="img" aria-label="${esc(title)}">
<style>
$STYLE
</style>
<rect class="bg" x="0" y="0" width="$width" height="$height"/>
$body</svg>
"""
    }

    private fun yAxisTitle(label: String, plot: Plot): String =
        """<text class="tx2" transform="translate(16,${n((plot.top + plot.bottom) / 2)}) rotate(-90)" text-anchor="middle" font-size="13">${esc(label)}</text>"""

    /** Greedy top-down nudge so labels keep at least [GAP] px between baselines, inside [lo]..[hi]. */
    private fun spread(labels: List<Label>, lo: Double, hi: Double): List<Pair<Label, Double>> {
        val gap = 15.0
        val sorted = labels.sortedBy { it.y }
        val ys = DoubleArray(sorted.size) { sorted[it].y.coerceIn(lo, hi) }
        for (i in 1 until ys.size) if (ys[i] - ys[i - 1] < gap) ys[i] = ys[i - 1] + gap
        for (i in ys.indices.reversed()) {
            if (ys[i] > hi) ys[i] = hi
            if (i + 1 < ys.size && ys[i + 1] - ys[i] < gap) ys[i] = ys[i + 1] - gap
        }
        return sorted.zip(ys.toList())
    }

    private fun niceAxis(lo: Double, hi: Double, target: Int, includeZero: Boolean): Axis {
        var a = if (includeZero) min(0.0, lo) else lo
        var b = hi
        if (b - a < 1e-9) { b = a + 1.0 }
        val raw = (b - a) / target
        val mag = 10.0.pow(floor(log10(raw)))
        val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
        a = floor(a / step + 1e-9) * step
        b = ceil(b / step - 1e-9) * step
        val ticks = generateSequence(a) { it + step }.takeWhile { it <= b + step * 1e-6 }.toList()
        return Axis(a, b, step, ticks)
    }

    private fun tick(v: Double, step: Double): String {
        val decimals = when { step >= 1 -> 0; step >= 0.1 -> 1; else -> 2 }
        return String.format(Locale.ROOT, "%.${decimals}f", if (abs(v) < 1e-9) 0.0 else v)
    }

    private fun wrap(text: String, maxChars: Int): List<String> {
        if (text.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var cur = ""
        for (w in text.split(" ")) {
            if (cur.isNotEmpty() && cur.length + 1 + w.length > maxChars) { lines += cur; cur = w } else cur = if (cur.isEmpty()) w else "$cur $w"
        }
        return lines + cur
    }

    private fun n(v: Double): String = String.format(Locale.ROOT, "%.1f", v)

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
