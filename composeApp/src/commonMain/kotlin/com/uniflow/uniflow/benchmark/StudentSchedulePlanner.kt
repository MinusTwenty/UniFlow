package com.uniflow.uniflow.benchmark

import com.uniflow.uniflow.home.LessonCard
import com.uniflow.uniflow.home.LessonNotificationSchedule
import com.uniflow.uniflow.home.buildUpcomingLessonSchedules
import com.uniflow.uniflow.settings.LessonNotificationLeadTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.coroutines.coroutineContext

data class StudentTimetable(val studentId: Int, val lessons: List<LessonCard>)

data class StudentSchedule(val studentId: Int, val notifications: List<LessonNotificationSchedule>)

internal fun studentBlock(count: Int, blockCount: Int, index: Int): IntRange {
    val baseSize = count / blockCount
    val remainder = count % blockCount
    val start = index * baseSize + minOf(index, remainder)
    val length = baseSize + if (index < remainder) 1 else 0
    return start until start + length
}

class StudentSchedulePlanner(
    private val fromDate: LocalDate,
    private val nowMillis: Long,
    private val timeZone: TimeZone,
    private val leadTime: LessonNotificationLeadTime
) {
    suspend fun sequential(timetables: List<StudentTimetable>): List<StudentSchedule> =
        planRange(timetables, 0, timetables.size)

    suspend fun parallel(timetables: List<StudentTimetable>, workers: Int): List<StudentSchedule> {
        require(workers > 0) { "A munkásszám legyen pozitív." }
        if (timetables.isEmpty()) return emptyList()

        val blockCount = minOf(workers, timetables.size)
        return coroutineScope {
            // Egy blokkhoz egy CPU-feladat tartozik, ezért legfeljebb blockCount dolgozhat egyszerre.
            List(blockCount) { index ->
                val range = studentBlock(timetables.size, blockCount, index)
                async(Dispatchers.Default) { planRange(timetables, range.first, range.last + 1) }
            }.awaitAll().flatten()
        }
    }

    private suspend fun planRange(
        timetables: List<StudentTimetable>,
        start: Int,
        end: Int
    ): List<StudentSchedule> = buildList(end - start) {
        for (index in start until end) {
            coroutineContext.ensureActive()
            val student = timetables[index]
            val notifications = buildUpcomingLessonSchedules(
                lessons = student.lessons,
                leadTime = leadTime,
                fromDate = fromDate,
                timeZone = timeZone,
                nowMillis = nowMillis
            )
            add(StudentSchedule(student.studentId, notifications))
        }
    }
}
