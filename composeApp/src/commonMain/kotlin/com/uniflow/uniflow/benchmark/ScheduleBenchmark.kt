@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.uniflow.uniflow.benchmark

import com.uniflow.uniflow.settings.LessonNotificationLeadTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlin.time.Duration
import kotlin.time.TimedValue
import kotlin.time.measureTimedValue

enum class BenchmarkPhase { GENERATION, SEQUENTIAL, PARALLEL, COMPARISON, PAIR_COMPLETE }

data class BenchmarkProgress(
    val phase: BenchmarkPhase,
    val warmingUp: Boolean = false,
    val completedPairs: Int = 0,
    val totalPairs: Int = 0
)

data class ScheduleBenchmarkResult(
    val studentCount: Int,
    val workers: Int,
    val seed: Int,
    val sequentialSamples: List<Duration>,
    val parallelSamples: List<Duration>,
    val resultsMatch: Boolean,
    val notificationCount: Int
) {
    val sequentialMedian = sequentialSamples.median()
    val parallelMedian = parallelSamples.median()
    val speedup = if (resultsMatch && parallelMedian > Duration.ZERO) sequentialMedian / parallelMedian else null
    // A nevező a beállított munkásszám akkor is, ha kevesebb a hallgató.
    val efficiency = speedup?.div(workers)
    val savedTime = sequentialMedian - parallelMedian
    val savedFraction = if (sequentialMedian > Duration.ZERO) savedTime / sequentialMedian else null
}

private fun List<Duration>.median(): Duration {
    val sorted = sorted()
    val middle = size / 2
    return if (size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}

object ScheduleBenchmark {
    val studentCounts = listOf(1, 10, 100, 1000, 10000)
    val workerCounts = listOf(1, 2, 4, 8)
    val repetitionCounts = listOf(10, 30, 50)
    internal const val batchSize = 1000
    private val measurementLock = Mutex()

    suspend fun run(
        studentCount: Int,
        workers: Int,
        seed: Int = 42,
        warmupPairs: Int = 2,
        measuredPairs: Int = 5,
        onProgress: suspend (BenchmarkProgress) -> Unit = {}
    ): ScheduleBenchmarkResult = measurementLock.withLock {
        withContext(Dispatchers.Default) {
            measure(studentCount, workers, seed, warmupPairs, measuredPairs, onProgress)
        }
    }

    private suspend fun measure(
        studentCount: Int, workers: Int, seed: Int, warmupPairs: Int, measuredPairs: Int,
        onProgress: suspend (BenchmarkProgress) -> Unit
    ): ScheduleBenchmarkResult {
        require(studentCount in studentCounts && workers in workerCounts)
        require(warmupPairs >= 0 && measuredPairs > 0)
        onProgress(BenchmarkProgress(BenchmarkPhase.GENERATION))
        val batches = generateTimetables(studentCount, seed).chunked(batchSize)
        val date = LocalDate(2025, 9, 22)
        val zone = TimeZone.of("Europe/Budapest")
        val planner = StudentSchedulePlanner(
            fromDate = date,
            nowMillis = date.atTime(7, 0).toInstant(zone).toEpochMilliseconds(),
            timeZone = zone,
            leadTime = LessonNotificationLeadTime.MINUTES_10
        )

        val sequentialSamples = mutableListOf<Duration>()
        val parallelSamples = mutableListOf<Duration>()
        var resultsMatch = true
        var notificationCount = 0
        for (index in -warmupPairs until measuredPairs) {
            suspend fun report(phase: BenchmarkPhase) = onProgress(BenchmarkProgress(
                phase, index < 0, if (index < 0) index + warmupPairs else index,
                if (index < 0) warmupPairs else measuredPairs
            ))
            var sequentialTime = Duration.ZERO
            var parallelTime = Duration.ZERO
            var count = 0
            for (batch in batches) {
                suspend fun measureSequential(): TimedValue<List<StudentSchedule>> {
                    report(BenchmarkPhase.SEQUENTIAL)
                    return measureTimedValue { planner.sequential(batch) }
                }
                suspend fun measureParallel(): TimedValue<List<StudentSchedule>> {
                    report(BenchmarkPhase.PARALLEL)
                    return measureTimedValue { planner.parallel(batch, workers) }
                }
                val sequential: TimedValue<List<StudentSchedule>>
                val parallel: TimedValue<List<StudentSchedule>>
                if (index % 2 == 0) {
                    sequential = measureSequential()
                    parallel = measureParallel()
                } else {
                    parallel = measureParallel()
                    sequential = measureSequential()
                }
                report(BenchmarkPhase.COMPARISON)
                if (sequential.value != parallel.value) resultsMatch = false
                count += sequential.value.sumOf { it.notifications.size }
                sequentialTime += sequential.duration
                parallelTime += parallel.duration
            }
            notificationCount = count
            if (index >= 0) {
                sequentialSamples += sequentialTime
                parallelSamples += parallelTime
            }
            val warmingUp = index < 0
            onProgress(BenchmarkProgress(BenchmarkPhase.PAIR_COMPLETE, warmingUp,
                if (warmingUp) index + warmupPairs + 1 else index + 1,
                if (warmingUp) warmupPairs else measuredPairs))
        }
        return ScheduleBenchmarkResult(studentCount, workers, seed, sequentialSamples, parallelSamples, resultsMatch, notificationCount)
    }
}
