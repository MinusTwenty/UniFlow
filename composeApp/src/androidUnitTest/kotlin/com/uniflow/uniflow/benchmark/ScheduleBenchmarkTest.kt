@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.uniflow.uniflow.benchmark

import com.uniflow.uniflow.home.buildUpcomingLessonSchedules
import com.uniflow.uniflow.settings.LessonNotificationLeadTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.DurationUnit

class ScheduleBenchmarkTest {
    @Test
    fun cancellationReleasesTheMeasurementLock() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val first = async {
            ScheduleBenchmark.run(10, 2) {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        val secondStarted = CompletableDeferred<Unit>()
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            ScheduleBenchmark.run(1, 1, warmupPairs = 0, measuredPairs = 1) { secondStarted.complete(Unit) }
        }
        assertFalse(secondStarted.isCompleted)
        first.cancelAndJoin()
        assertTrue(second.await().resultsMatch)
    }

    @Test
    fun reportsPhasesAndCountsOnlyMeasuredPairs() = runBlocking {
        val events = mutableListOf<BenchmarkProgress>()
        val result = ScheduleBenchmark.run(10, 4, warmupPairs = 2, measuredPairs = 10) { events.add(it) }
        assertEquals(BenchmarkPhase.GENERATION, events.first().phase)
        assertEquals(2, events.count { it.warmingUp && it.phase == BenchmarkPhase.SEQUENTIAL })
        assertEquals(10, events.count { !it.warmingUp && it.phase == BenchmarkPhase.PARALLEL })
        assertEquals(10, result.parallelSamples.size)
        assertEquals(BenchmarkProgress(BenchmarkPhase.PAIR_COMPLETE, false, 10, 10), events.last())
        assertTrue(result.notificationCount in 1..320)
        assertEquals(result.sequentialMedian - result.parallelMedian, result.savedTime)
    }

    @Test
    fun preservesStudentsAndNotificationOrder() = runBlocking {
        val date = LocalDate(2025, 9, 22)
        val zone = TimeZone.UTC
        val now = date.atTime(7, 0).toInstant(zone).toEpochMilliseconds()
        val leadTime = LessonNotificationLeadTime.MINUTES_10
        val planner = StudentSchedulePlanner(date, now, zone, leadTime)
        val generated = generateTimetables(10, seed = 42)
        assertEquals(generated, generateTimetables(10, seed = 42))
        val students = generated.reversed() + StudentTimetable(20, emptyList())
        val expected = students.map { student ->
            StudentSchedule(student.studentId, buildUpcomingLessonSchedules(
                student.lessons, leadTime, date, zone, nowMillis = now
            ))
        }
        assertTrue(expected.first().notifications.isNotEmpty())
        assertEquals(expected, planner.sequential(students))
        for (workers in ScheduleBenchmark.workerCounts) {
            assertEquals(expected, planner.parallel(students, workers))
            assertEquals(emptyList(), planner.parallel(emptyList(), workers))
        }
    }

    @Test
    fun benchmarkMatrix() = runBlocking {
        println("Hallgatók | Munkások | Szekvenciális (ms) | Párhuzamos (ms) | Gyorsulás | Hatékonyság (%) | Egyezés")
        for (students in ScheduleBenchmark.studentCounts) {
            for (workers in ScheduleBenchmark.workerCounts) {
                val result = ScheduleBenchmark.run(students, workers)
                println(listOf(
                    students, workers,
                    result.sequentialMedian.toString(DurationUnit.MILLISECONDS, 3),
                    result.parallelMedian.toString(DurationUnit.MILLISECONDS, 3),
                    result.speedup, result.efficiency?.times(100), result.resultsMatch
                ).joinToString(" | "))
                assertTrue(result.resultsMatch, "Eltérés: $students hallgató, $workers munkás")
                assertEquals(5, result.sequentialSamples.size)
                assertEquals(5, result.parallelSamples.size)
            }
        }
    }
}
