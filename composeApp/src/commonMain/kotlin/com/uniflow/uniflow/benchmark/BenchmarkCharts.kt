package com.uniflow.uniflow.benchmark

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.uniflow.uniflow.ui.theme.UniFlowTheme
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.DurationUnit

private fun Double.number(): String {
    val scaled = (abs(this) * 100).roundToLong()
    return (if (this < 0 && scaled != 0L) "−" else "") +
        (scaled / 100).toString() + "," + (scaled % 100).toString().padStart(2, '0')
}

private fun Duration.ms() = toDouble(DurationUnit.MILLISECONDS)
private fun Double?.label(unit: String) = this?.let { it.number() + unit } ?: "—"

@Composable
internal fun MeasurementCard(result: ScheduleBenchmarkResult) {
    val colors = UniFlowTheme.colors
    LabCard("Egyedi mérés") {
        Text("${result.studentCount} órarend · ${result.workers} feldolgozó · ${result.sequentialSamples.size} futtatás")
        val seq = result.sequentialMedian.ms()
        val par = result.parallelMedian.ms()
        val maximum = maxOf(seq, par)
        MetricBar("Szekvenciális futási idő", seq, maximum, colors.warning, " ms")
        MetricBar("Párhuzamos futási idő", par, maximum, colors.success, " ms")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column { Text("Gyorsulás"); Text(result.speedup.label("×"), style = MaterialTheme.typography.headlineSmall) }
            Column { Text("Hatékonyság"); Text(result.efficiency?.times(100).label("%"), style = MaterialTheme.typography.headlineSmall) }
        }
        val slower = result.savedTime < Duration.ZERO
        val timeLabel = if (slower) "A párhuzamos futás lassabb" else "Megtakarított idő"
        Text("$timeLabel · ${abs(result.savedTime.ms()).number()} ms (${result.savedFraction?.let { abs(it) * 100 }.label("%")})",
            style = MaterialTheme.typography.titleMedium)
        Text("${result.notificationCount} generált értesítés / futás")
        Text(if (result.resultsMatch) "A teljes eredmény minden futáspárban egyezik." else "Eltérés a két eredmény között.",
            color = if (result.resultsMatch) colors.textPrimary else colors.danger)
    }
}

@Composable
private fun MetricBar(label: String, value: Double, maximum: Double, color: Color, unit: String) {
    Text(label)
    Text(value.number() + unit, style = MaterialTheme.typography.headlineSmall)
    Box(Modifier.fillMaxWidth().height(9.dp).background(UniFlowTheme.colors.divider, RoundedCornerShape(6.dp))) {
        if (maximum > 0) Spacer(Modifier.fillMaxWidth((value / maximum).toFloat().coerceIn(0f, 1f))
            .fillMaxHeight().background(color, RoundedCornerShape(6.dp)))
    }
}

@Composable
internal fun AssignmentCard(students: Int, workers: Int) {
    val count = minOf(students, ScheduleBenchmark.batchSize)
    LabCard("Feladatok elosztása") {
        Text("Az ábra a kiválasztott beállítás elméleti kiosztását mutatja. A blokkokban a hallgatók sorszáma látható.")
        if (count < students) {
            Text("A $students órarendet legfeljebb $count fős adagokban dolgozzuk fel. Az ábrán az első adag látható.",
                style = MaterialTheme.typography.bodySmall)
        }
        Text("Szekvenciális feldolgozás", style = MaterialTheme.typography.titleMedium)
        Text("Egy feldolgozó egymás után dolgozza fel az összes hallgató órarendjét.")
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val groups = minOf(count, 4)
            repeat(groups) { i ->
                val first = i * count / groups + 1
                val last = (i + 1) * count / groups
                TaskBlock(Modifier.weight(1f), first, last, UniFlowTheme.colors.warning)
            }
        }
        Text("Párhuzamos feldolgozás", style = MaterialTheme.typography.titleMedium)
        Text("A hallgatók órarendjeit kisebb csoportokra osztjuk, így több feldolgozó egyszerre végezheti el a számításokat.")
        val active = minOf(count, workers)
        repeat(workers) { i ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Feldolgozó ${i + 1}", Modifier.width(110.dp))
                if (i < active) {
                    val range = studentBlock(count, active, i)
                    TaskBlock(Modifier.weight(1f), range.first + 1, range.last + 1, UniFlowTheme.colors.success)
                } else Text("Nincs kiosztott órarend")
            }
        }
    }
}

@Composable
private fun TaskBlock(modifier: Modifier, first: Int, last: Int, color: Color) {
    Box(modifier.background(color.copy(alpha = 0.26f), RoundedCornerShape(5.dp)).padding(4.dp),
        contentAlignment = Alignment.Center) {
        Text(if (first == last) "$first" else "$first–$last", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun ScalingResults(results: List<ScheduleBenchmarkResult>) {
    val colors = UniFlowTheme.colors
    var workers by remember { mutableIntStateOf(results.first().workers) }
    val rows = results.filter { it.workers == workers }
    LabCard("Skálázódási teszt · mért eredmények") {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            TableRow(listOf("Hallgatók száma", "Feldolgozók száma", "Szekvenciális idő (ms)", "Párhuzamos idő (ms)", "Gyorsulás", "Hatékonyság", "Egyezés"))
            for (r in results) TableRow(listOf(r.studentCount.toString(), r.workers.toString(),
                r.sequentialMedian.ms().number(), r.parallelMedian.ms().number(), r.speedup.label("×"),
                r.efficiency?.times(100).label("%"), if (r.resultsMatch) "Igen" else "Nem"))
        }
        Choices("Párhuzamos feldolgozók száma a diagramokon", results.map { it.workers }.distinct(), workers, true) { workers = it }
        val firstGain = rows.firstOrNull { (it.speedup ?: 0.0) > 1.0 }
        Text(if (firstGain != null) "Az eddigi mérésekben $workers feldolgozóval először ${firstGain.studentCount} hallgatónál volt gyorsabb a párhuzamos futás."
            else "Az eddigi mérésekben $workers feldolgozóval még nem látható gyorsulás.")
        Text("Futási idő", style = MaterialTheme.typography.titleMedium)
        LinePlot(listOf(
            Curve("Szekvenciális", colors.warning, rows.map { it.sequentialMedian.ms() }),
            Curve("Párhuzamos", colors.success, rows.map { it.parallelMedian.ms() })
        ), "ms")
        Text("Gyorsulás", style = MaterialTheme.typography.titleMedium)
        LinePlot(listOf(Curve("$workers feldolgozó", colors.success, rows.map { it.speedup })), "×", 1.0)
        Text("Hatékonyság a feldolgozók száma szerint", style = MaterialTheme.typography.titleMedium)
        val sizes = results.map { it.studentCount }.distinct()
        var size by remember { mutableIntStateOf(sizes.first()) }
        Choices("Hallgatók száma", sizes, size, true) { size = it }
        val ratings = results.filter { it.studentCount == size }
        val maximum = maxOf(100.0, ratings.maxOf { (it.efficiency ?: 0.0) * 100 })
        ratings.forEach { r ->
            val efficiency = r.efficiency
            if (efficiency == null) Text("${r.workers} feldolgozó · —")
            else MetricBar("${r.workers} feldolgozó", efficiency * 100, maximum, colors.success, "%")
        }
    }
}

@Composable
private fun TableRow(cells: List<String>) {
    Row { cells.forEach { Text(it, Modifier.width(86.dp).padding(vertical = 3.dp), style = MaterialTheme.typography.bodySmall) } }
}

private data class Curve(val name: String, val color: Color, val values: List<Double?>)

@Composable
private fun LinePlot(curves: List<Curve>, unit: String, reference: Double? = null) {
    val sizes = ScheduleBenchmark.studentCounts
    val top = maxOf(reference ?: 0.0, curves.maxOf { it.values.filterNotNull().maxOrNull() ?: 0.0 })
    val axis = UniFlowTheme.colors.textSecondary
    Text("0 – ${top.number()} $unit", style = MaterialTheme.typography.labelMedium)
    Canvas(Modifier.fillMaxWidth().height(100.dp)) {
        fun x(i: Int) = size.width * (i + 0.5f) / sizes.size
        fun y(value: Double) = size.height * (1f - (if (top > 0) value / top else 0.0).toFloat())
        drawLine(axis, Offset(x(0), size.height), Offset(x(sizes.lastIndex), size.height))
        if (reference != null) drawLine(axis, Offset(x(0), y(reference)), Offset(x(sizes.lastIndex), y(reference)))
        curves.forEach { curve ->
            var previous: Offset? = null
            curve.values.forEachIndexed { index, value ->
                val point = value?.let { Offset(x(index), y(it)) }
                if (point != null) {
                    previous?.let { drawLine(curve.color, it, point, 2.dp.toPx()) }
                    drawCircle(curve.color, 3.dp.toPx(), point)
                }
                previous = point
            }
        }
    }
    Row { sizes.forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text("$it", style = MaterialTheme.typography.labelSmall) } } }
    Text("Hallgatók száma" + if (reference == null) "" else " · Referenciavonal: 1×", style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        curves.forEach { curve -> Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(10.dp).background(curve.color))
            Text(curve.name, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
        } }
    }
}
