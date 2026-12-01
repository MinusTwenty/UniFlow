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
    val processors = remember { processorCount() }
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
                status = if (all) "A skálázódási teszt befejeződött." else "A mérés befejeződött."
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
                Choices("Hallgatók száma", ScheduleBenchmark.studentCounts, students, !busy) { students = it }
                Choices("Párhuzamos feldolgozók száma", ScheduleBenchmark.workerCounts, workers, !busy) { workers = it }
                Text("Elérhető logikai processzorok száma: $processors")
                Text("A beállítás azt jelzi, legfeljebb hány csoport dolgozhat egyszerre. " +
                    "Ez eltérhet a logikai processzorok számától, mert több csoport is osztozhat egy processzoron.",
                    style = MaterialTheme.typography.bodySmall)
                Choices("Futtatások száma", ScheduleBenchmark.repetitionCounts, repetitions, !busy) { repetitions = it }
                Text("Minden futtatáskor mindkét változat sorra kerül. A kijelzett idő a sorba rendezett " +
                    "idők középső értéke, páros darabszámnál a két középső átlaga. Így egy kiugróan " +
                    "gyors vagy lassú futtatás kevésbé befolyásolja az eredményt.",
                    style = MaterialTheme.typography.bodySmall)
                if (!busy) {
                    Button({ start(false) }, Modifier.fillMaxWidth()) { Text("Teljesítménymérés indítása") }
                    OutlinedButton({ start(true) }, Modifier.fillMaxWidth()) { Text("Skálázódási teszt · $optionCount kombináció") }
                } else {
                    val pairFraction = if (current.warmingUp || current.totalPairs == 0) 0f
                        else current.completedPairs.toFloat() / current.totalPairs
                    val fraction = if (series) (scaling.size + pairFraction) / optionCount else pairFraction
                    LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    if (series) Text("${scaling.size} / $optionCount kész · ${currentConfig.first} hallgató · ${currentConfig.second} feldolgozó")
                    val phase = when (current.phase) {
                        BenchmarkPhase.GENERATION -> "Adatgenerálás"
                        BenchmarkPhase.SEQUENTIAL -> "Szekvenciális tervezés"
                        BenchmarkPhase.PARALLEL -> "Párhuzamos tervezés"
                        BenchmarkPhase.COMPARISON -> "Eredmények ellenőrzése"
                        BenchmarkPhase.PAIR_COMPLETE -> "Futáspár befejezve"
                    }
                    Text(phase, style = MaterialTheme.typography.titleMedium)
                    if (current.totalPairs > 0) {
                        val label = if (current.warmingUp) "Bemelegítés" else "Futtatások száma"
                        Text("$label · ${current.completedPairs} / ${current.totalPairs} kész")
                    }
                    OutlinedButton({ job?.cancel() }, Modifier.fillMaxWidth()) { Text("Megszakítás") }
                }
                if (status.isNotEmpty()) Text(status)
            }
            single?.let { MeasurementCard(it) }
            AssignmentCard(students, workers)
            if (scaling.isNotEmpty()) ScalingResults(scaling.toList())
            LabGuide()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LabGuide() {
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    LabCard("Hogyan működik a mérés?") {
        GuideAnswer("Mit párhuzamosítottunk?",
            "Az UniFlow kiszámítja, hogy a hallgató mikor kapjon értesítést a következő óráiról. " +
                "A laborban akár több ezer hallgatóhoz generálunk órarendet. Ezek értesítési terveit egymástól függetlenül készíthetjük el.")
        GuideAnswer("Hogyan működött eredetileg?",
            "Az alkalmazás a bejelentkezett hallgató órarendjét nézi át, és legfeljebb 32 közelgő értesítést tervez. " +
                "A labor szekvenciális változata ugyanezt megismétli sorban minden teszthallgatónál.")
        GuideAnswer("Hogyan működik a párhuzamos változat?",
            "Minden feldolgozó kap egy csoportot, és sorban elkészíti a hozzá tartozó hallgatók terveit. " +
                "A végén az eredményeket a hallgatók eredeti sorrendjében egyesítjük.")
        GuideAnswer("Miért lehet gyorsabb a párhuzamos megoldás?",
            "Egy hallgató terve elkészíthető a többiek eredménye nélkül. Így több processzormagon egyszerre haladhat a munka.")
        GuideAnswer("Miért lehet kisebb adatmennyiségnél lassabb?",
            "A csoportok kiosztása, a feladatok indítása és az eredmények összegyűjtése is időbe kerül. " +
                "Néhány órarendnél ez tovább tarthat, mint amennyit az egyidejű számolással nyerünk.")
        GuideAnswer("Mit jelent a gyorsulás?",
            "Megmutatja, hányszor annyi ideig tartott a szekvenciális futás, mint a párhuzamos. " +
                "Az 1× azonos időt jelent, 1× felett a párhuzamos változat gyorsabb.")
        GuideAnswer("Mit jelent a hatékonyság?",
            "A mért gyorsulást a beállított feldolgozók számához viszonyítjuk. " +
                "A 100% azt jelenti, hogy a gyorsulás éppen annyiszoros, ahány feldolgozót választottunk.")
        GuideAnswer("Miért futtatjuk le többször ugyanazt a mérést?",
            "A telefon közben más feladatokat is végezhet. Több futtatás középső időértéke jobban jellemzi a szokásos futást.")
        GuideAnswer("Hogyan ellenőrizzük, hogy mindkét algoritmus helyesen működik?",
            "Ugyanazokat az órarendeket és időpontot adjuk mindkét változatnak. Minden futáspár után " +
                "hallgatónként összehasonlítjuk az értesítések összes adatát és sorrendjét. Az egyezés azt igazolja, " +
                "hogy a párhuzamos változat ezen a bemeneten ugyanazt adta, mint az eredeti tervező.")
        GuideAnswer("Mit mutat meg a skálázódási teszt?",
            "Több hallgatói létszámot kipróbálunk minden választható feldolgozószámmal. " +
                "A görbéken látható, melyik mért létszámnál hozott először időnyereséget a párhuzamosítás ezen az eszközön.")
    }
    LabCard("Részletes technikai adatok") {
        TextButton(onClick = { detailsOpen = !detailsOpen }) {
            Text(if (detailsOpen) "Adatok elrejtése" else "Adatok megjelenítése")
        }
        if (detailsOpen) {
            GuideAnswer("Feldolgozás ütemezése", "A mérés a Dispatchers.Default ütemezőt használja. " +
                "A párhuzamos változat minden kiosztott csoporthoz külön coroutine-t indít.")
            GuideAnswer("Bemelegítés és időmérés", "Mindkét változat kétszer lefut bemelegítésként. Ezután felváltva " +
                "kezdjük a futtatásokat a két változattal. A kijelzett futási idő a mért idők mediánja. " +
                "A mérés a párhuzamos feladatok indítását és az eredmények egyesítését is tartalmazza.")
            GuideAnswer("Képletek", "Gyorsulás = szekvenciális futási idő / párhuzamos futási idő.\n" +
                "Hatékonyság (%) = 100 × gyorsulás / beállított párhuzamos feldolgozók száma.")
        }
    }
}

@Composable
private fun GuideAnswer(question: String, answer: String) {
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(question, style = MaterialTheme.typography.titleMedium)
        Text(answer, style = MaterialTheme.typography.bodyMedium, color = UniFlowTheme.colors.textSecondary)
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
