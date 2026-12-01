package com.uniflow.uniflow.benchmark

import com.uniflow.uniflow.home.LessonCard
import kotlin.random.Random
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

internal suspend fun generateTimetables(studentCount: Int, seed: Int): List<StudentTimetable> {
    val random = Random(seed)
    val timeSlots = listOf("08:00-09:30", "09:40-11:10", "11:20-12:50", "13:15-14:45", "15:00-16:30")
    val weekTypes = listOf("EVERY", "ODD", "EVEN")

    return List(studentCount) { index ->
        coroutineContext.ensureActive()
        val studentId = index + 1
        // A 25 különböző heti idősávból ismétlés nélkül választunk.
        val slots = (0 until 5 * timeSlots.size).shuffled(random).take(random.nextInt(8, 15))
        val lessons = slots.sorted().map { slot ->
            val course = random.nextInt(1, 41)
            LessonCard(
                lessonId = studentId.toLong() * 100 + slot,
                dayOfWeek = (slot / timeSlots.size + 1).toLong(),
                code = "T$course",
                title = "Tantárgy $course",
                time = timeSlots[slot % timeSlots.size],
                room = "G${random.nextInt(100, 120)}",
                building = "GIK",
                teacher = "Oktató $course",
                lessonType = "LECTURE",
                groupCode = "A",
                credits = 3,
                weekType = weekTypes.random(random),
                note = null,
                validFrom = "2025-09-15",
                validTo = "2025-12-13"
            )
        }
        StudentTimetable(studentId, lessons)
    }
}
