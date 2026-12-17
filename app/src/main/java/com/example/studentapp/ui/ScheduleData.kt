package com.example.studentapp.ui

import java.util.Calendar

data class CourseSlot(
    val subject: String,
    val start: String,
    val end: String,
    val room: String,
    val teacher: String
) {
    val timeRange: String get() = "$start – $end"
    val startMinutes: Int get() = start.substringBefore(':').toInt() * 60 + start.substringAfter(':').toInt()
}

/** Emploi du temps de la semaine (lundi = 1 … vendredi = 5). */
object ScheduleData {

    val week: Map<Int, List<CourseSlot>> = mapOf(
        1 to listOf(
            CourseSlot("Mathématiques", "08:00", "10:00", "Salle B-101", "Prof. Dupont"),
            CourseSlot("Développement Web", "10:00", "12:00", "Salle B-204", "Prof. Martin"),
            CourseSlot("Physique", "14:00", "16:00", "Salle A-205", "Prof. Bernard")
        ),
        2 to listOf(
            CourseSlot("Développement Web", "10:00", "12:00", "Salle B-204", "Prof. Martin"),
            CourseSlot("Base de données", "14:00", "16:00", "Salle C-101", "Prof. Leroy"),
            CourseSlot("Réseaux", "16:30", "18:00", "Salle A-105", "Prof. Moreau")
        ),
        3 to listOf(
            CourseSlot("Chimie", "08:00", "10:00", "Labo C-02", "Prof. Lefèvre"),
            CourseSlot("Mathématiques", "10:00", "12:00", "Salle B-101", "Prof. Dupont"),
            CourseSlot("Anglais", "14:00", "15:30", "Salle B-103", "Prof. Smith")
        ),
        4 to listOf(
            CourseSlot("Base de données", "08:00", "10:00", "Salle C-101", "Prof. Leroy"),
            CourseSlot("Physique", "10:00", "12:00", "Salle A-205", "Prof. Bernard"),
            CourseSlot("Développement Web", "14:00", "16:00", "Salle B-204", "Prof. Martin")
        ),
        5 to listOf(
            CourseSlot("Réseaux", "08:00", "10:00", "Salle A-105", "Prof. Moreau"),
            CourseSlot("Mathématiques", "10:00", "12:00", "Salle B-101", "Prof. Dupont")
        )
    )

    val dayShort = listOf("Lun", "Mar", "Mer", "Jeu", "Ven")

    /** Jour de la semaine courant, ramené entre 1 (lundi) et 5 (vendredi). */
    fun todayIndex(now: Calendar = Calendar.getInstance()): Int {
        val d = now.get(Calendar.DAY_OF_WEEK) // dimanche = 1
        return when (d) {
            Calendar.SATURDAY, Calendar.SUNDAY -> 1
            else -> d - 1
        }
    }

    /** Dates (jour du mois) du lundi au vendredi de la semaine courante. */
    fun weekDates(now: Calendar = Calendar.getInstance()): List<Int> {
        val c = now.clone() as Calendar
        val d = c.get(Calendar.DAY_OF_WEEK)
        when (d) {
            Calendar.SATURDAY -> c.add(Calendar.DAY_OF_MONTH, 2)
            Calendar.SUNDAY -> c.add(Calendar.DAY_OF_MONTH, 1)
            else -> c.add(Calendar.DAY_OF_MONTH, Calendar.MONDAY - d)
        }
        return (0 until 5).map { offset ->
            (c.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
                .get(Calendar.DAY_OF_MONTH)
        }
    }

    /** Prochain cours à venir (aujourd'hui ou jours suivants) avec son libellé de jour. */
    fun nextCourse(now: Calendar = Calendar.getInstance()): Pair<String, CourseSlot>? {
        val dow = now.get(Calendar.DAY_OF_WEEK)
        val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
        val today = todayIndex(now)
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)

        if (!isWeekend) {
            week[today].orEmpty().firstOrNull { it.startMinutes > minutes }
                ?.let { return "Aujourd'hui" to it }
        }
        val names = listOf("Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi")
        for (step in 1..5) {
            val day = if (isWeekend) step else ((today - 1 + step) % 5) + 1
            val first = week[day].orEmpty().firstOrNull() ?: continue
            val label = if (!isWeekend && step == 1 && day == today + 1) "Demain" else names[day - 1]
            return label to first
        }
        return null
    }

    /** Nombre de cours restants aujourd'hui. */
    fun remainingToday(now: Calendar = Calendar.getInstance()): Int {
        val dow = now.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return 0
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        return week[todayIndex(now)].orEmpty().count { it.startMinutes > minutes }
    }
}
