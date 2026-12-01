package com.uniflow.uniflow.benchmark

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.uniflow.uniflow.ui.theme.UniFlowBackground
import com.uniflow.uniflow.ui.theme.UniFlowGlassCard
import com.uniflow.uniflow.ui.theme.UniFlowTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal expect fun processorCount(): Int

@Composable
internal fun PerformanceLab(onBack: () -> Unit) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(
        usePlatformDefaultWidth = false, dismissOnClickOutside = false
    )) {
        UniFlowBackground {
            CompositionLocalProvider(LocalContentColor provides UniFlowTheme.colors.textPrimary) {
                LabContent(onBack)
            }
        }
    }
}

@Composable
private fun LabContent(onBack: () -> Unit) {
    var students by rememberSaveable { mutableIntStateOf(100) }
    var workers by rememberSaveable { mutableIntStateOf(4) }
    var repetitions by rememberSaveable { mutableIntStateOf(10) }
    var single by remember { mutableStateOf<ScheduleBenchmarkResult?>(null) }
    val scaling = remember { mutableStateListOf<ScheduleBenchmarkResult>() }
    val progress = remember { MutableStateFlow(BenchmarkProgress(BenchmarkPhase.GENERATION)) }
    val current by progress.collectAsState()
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("") }
    var series by remember { mutableStateOf(false) }
    var currentConfig by remember { mutableStateOf(0 to 0) }
    var infoOpen by rememberSaveable { mutableStateOf(false) }
    val busy = job != null
    val optionCount = ScheduleBenchmark.studentCounts.size * ScheduleBenchmark.workerCounts.size

    fun start(all: Boolean) {
        if (job != null) return
        series = all
        if (all) scaling.clear() else single = null
        status = ""
        val configs = if (all) ScheduleBenchmark.studentCounts.flatMap { count ->
            ScheduleBenchmark.workerCounts.map { count to it }
        } else listOf(students to workers)
        job = scope.launch {
            try {
                for (config in configs) {
                    currentConfig = config
                    progress.value = BenchmarkProgress(BenchmarkPhase.GENERATION)
                    val result = ScheduleBenchmark.run(config.first, config.second, measuredPairs = repetitions) {
                        progress.value = it
                    }
                    if (all) scaling.add(result) else single = result
                }
                status = if (all) "A skálázási mérés befejeződött." else "A mérés befejeződött."
            } catch (cancelled: CancellationException) {
                status = "Mérés megszakítva."
                throw cancelled
            } catch (error: Exception) {
                status = "A mérés sikertelen. ${error.message.orEmpty()}"
            } finally {
                job = null
            }
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Performance Lab", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onBack) { Text("Vissza") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LabCard("Mérés beállítása") {
                Choices("Hallgatók", ScheduleBenchmark.studentCounts, students, !busy) { students = it }
                Choices("Munkások", ScheduleBenchmark.workerCounts, workers, !busy) { workers = it }
                Choices("Mért ismétlések", ScheduleBenchmark.repetitionCounts, repetitions, !busy) { repetitions = it }
                if (!busy) {
                    Button({ start(false) }, Modifier.fillMaxWidth()) { Text("Benchmark indítása") }
                    OutlinedButton({ start(true) }, Modifier.fillMaxWidth()) { Text("Scaling Test · $optionCount kombináció") }
                } else {
                    val pairFraction = if (current.warmingUp || current.totalPairs == 0) 0f
                        else current.completedPairs.toFloat() / current.totalPairs
                    val fraction = if (series) (scaling.size + pairFraction) / optionCount else pairFraction
                    LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    if (series) Text("${scaling.size} / $optionCount kész · ${currentConfig.first} hallgató · ${currentConfig.second} munkás")
                    val phase = when (current.phase) {
                        BenchmarkPhase.GENERATION -> "Adatgenerálás"
                        BenchmarkPhase.SEQUENTIAL -> "Szekvenciális tervezés"
                        BenchmarkPhase.PARALLEL -> "Párhuzamos tervezés"
                        BenchmarkPhase.COMPARISON -> "Eredmények ellenőrzése"
                        BenchmarkPhase.PAIR_COMPLETE -> "Futáspár befejezve"
                    }
                    Text(phase, style = MaterialTheme.typography.titleMedium)
                    if (current.totalPairs > 0) {
                        val label = if (current.warmingUp) "Bemelegítés" else "Mért ismétlések"
                        Text("$label · ${current.completedPairs} / ${current.totalPairs} kész")
                    }
                    OutlinedButton({ job?.cancel() }, Modifier.fillMaxWidth()) { Text("Megszakítás") }
                }
                if (status.isNotEmpty()) Text(status)
            }
            single?.let { MeasurementCard(it) }
            AssignmentCard(students, workers)
            if (scaling.isNotEmpty()) ScalingResults(scaling.toList())
            LabCard("Technikai információk") {
                TextButton({ infoOpen = !infoOpen }) { Text(if (infoOpen) "Részletek bezárása" else "Részletek megnyitása") }
                if (infoOpen) {
                    val processors = remember { processorCount() }
                    Text("Az UniFlow egy hallgató órarendjéből legfeljebb 32 közelgő értesítést tervez. A labor ugyanezt a függvényt futtatja generált órarendeken, rögzített időponttal és véletlenmaggal.")
                    Text("A szekvenciális változat sorban járja be a hallgatókat. A párhuzamos változat közel azonos méretű blokkokat oszt ki. A munkások saját listát készítenek, majd az eredmények a bemenet sorrendjében egyesülnek.")
                    Text("Diszpécser: Dispatchers.Default · Elérhető logikai processzorok: $processors")
                    Text("Két bemelegítő futáspár után a mért futások sorrendje felváltva indul a két változattal. A kijelzett idő a medián. Ezer hallgató felett az azonos méretű részmérések ideje ismétlésenként összeadódik.")
                    Text("Gyorsulás = szekvenciális idő / párhuzamos idő. Hatékonyság (%) = 100 × gyorsulás / beállított munkásszám.")
                    Text("Kis órarendkötegnél a feladatok indítása és az eredmények egyesítése hosszabb lehet, mint a több magon megtakarított számítási idő.")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun LabCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    UniFlowGlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
internal fun Choices(label: String, options: List<Int>, selected: Int, enabled: Boolean, select: (Int) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { value ->
            FilterChip(selected = selected == value, onClick = { select(value) }, enabled = enabled,
                label = { Text(value.toString()) })
        }
    }
}
