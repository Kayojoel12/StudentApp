package com.example.studentapp

import android.os.Bundle
import android.view.LayoutInflater
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.teacher.TeacherBaseActivity
import com.example.studentapp.teacher.TeacherProfileRow
import com.example.studentapp.teacher.TeacherSupportRow
import com.example.studentapp.ui.SubjectRow
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class IdOnly(val id: String)

@Serializable
private data class AttendanceStatusRow(
    @SerialName("student_id") val studentId: String,
    val status: String
)

/** Tableau de bord du professeur. */
class TeacherDashboardActivity : TeacherBaseActivity() {

    override val navKey = "home"

    override fun onScreenCreated(savedInstanceState: Bundle?) {
        UiKit.header(
            findViewById(R.id.screenHeader),
            title = "Tableau de bord",
            actionIcon = R.drawable.ic_refresh,
            actionDescription = "Actualiser",
            onAction = { reload() }
        )
        reload()
    }

    override fun reload() {
        lifecycleScope.launch {
            setLoading(true)
            val client = SupabaseClient.client

            val profileJob = async {
                runCatching {
                    client.from("profiles").select { filter { eq("id", teacherId) } }
                        .decodeSingleOrNull<TeacherProfileRow>()
                }.getOrNull()
            }
            val subjectsJob = async {
                runCatching { client.postgrest.rpc("teacher_my_subjects").decodeList<SubjectRow>() }
            }
            val studentsJob = async {
                runCatching {
                    client.from("profiles").select(Columns.list("id")) {
                        filter { eq("role", "student") }
                    }.decodeList<IdOnly>().size
                }.getOrNull()
            }
            val supportsJob = async {
                runCatching {
                    client.from("supports").select {
                        filter { eq("teacher_id", teacherId) }
                        order("created_at", Order.DESCENDING)
                    }.decodeList<TeacherSupportRow>()
                }.getOrDefault(emptyList())
            }
            val attendanceJob = async {
                runCatching {
                    client.from("attendance").select(Columns.list("student_id", "status")) {
                        filter { eq("teacher_id", teacherId) }
                    }.decodeList<AttendanceStatusRow>()
                }.getOrDefault(emptyList())
            }

            val profile = profileJob.await()
            val subjectsResult = subjectsJob.await()
            val subjects = subjectsResult.getOrDefault(emptyList())
            val students = studentsJob.await()
            val supports = supportsJob.await()
            val attendance = attendanceJob.await()
            setLoading(false)

            render(profile, subjects, students, supports, attendance)
            subjectsResult.exceptionOrNull()?.let { toast(friendlyError(it)) }
        }
    }

    private fun render(
        profile: TeacherProfileRow?,
        subjects: List<SubjectRow>,
        students: Int?,
        supports: List<TeacherSupportRow>,
        attendance: List<AttendanceStatusRow>
    ) {
        content.removeAllViews()
        val inflater = LayoutInflater.from(this)

        // ---- Salutation + carte matières + statistiques ----
        val hero = inflater.inflate(R.layout.view_teacher_hero, content, false)
        val name = profile?.displayName?.takeIf { it.isNotBlank() } ?: UiKit.nameFromEmail(profile?.email)
        hero.findViewById<TextView>(R.id.heroGreeting).text = "Bonjour, $name 👋"
        hero.findViewById<TextView>(R.id.heroSubtitle).text =
            listOfNotNull("Professeur", profile?.specialty?.takeIf { it.isNotBlank() })
                .joinToString(" • ")
        hero.findViewById<TextView>(R.id.heroCount).text = subjects.size.toString()
        hero.findViewById<TextView>(R.id.heroDetail).text =
            "${supports.size} support(s) • ${subjects.sumOf { it.sessionsCount }} séance(s) d'appel"
        hero.findViewById<android.view.View>(R.id.heroCard).setOnClickListener {
            open(TeacherSubjectsActivity::class.java)
        }

        val grid = hero.findViewById<GridLayout>(R.id.heroStats)
        val absences = attendance.count { it.status == "absent" }
        val late = attendance.count { it.status == "late" }
        data class Stat(val label: String, val value: String, @DrawableRes val icon: Int, val tone: Tone, val action: () -> Unit)
        listOf(
            Stat("Étudiants", students?.toString() ?: "—", R.drawable.ic_school, Tone.BLUE) { open(TeacherStudentsActivity::class.java) },
            Stat("Supports", supports.size.toString(), R.drawable.ic_download, Tone.PURPLE) { open(TeacherCoursesActivity::class.java) },
            Stat("Absences", absences.toString(), R.drawable.ic_error_circle, Tone.RED) { open(TeacherAttendanceActivity::class.java) },
            Stat("Retards", late.toString(), R.drawable.ic_time, Tone.AMBER) { open(TeacherAttendanceActivity::class.java) }
        ).forEach { stat ->
            val card = inflater.inflate(R.layout.item_admin_stat, grid, false)
            UiKit.styleTile(card.findViewById(R.id.statTile), card.findViewById(R.id.statIcon), stat.icon, stat.tone)
            card.findViewById<TextView>(R.id.statValue).text = stat.value
            card.findViewById<TextView>(R.id.statLabel).text = stat.label
            card.isClickable = true
            card.setOnClickListener { stat.action() }
            grid.addView(card)
        }
        content.addView(hero)

        // ---- Actions rapides ----
        addSection("Actions rapides")
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        data class Quick(val label: String, @DrawableRes val icon: Int, val tone: Tone, val action: () -> Unit)
        listOf(
            Quick("Faire\nl'appel", R.drawable.ic_check_circle, Tone.GREEN) { open(TeacherAttendanceActivity::class.java) },
            Quick("Ajouter un\nsupport", R.drawable.ic_add, Tone.BLUE) { open(AddSupportActivity::class.java) },
            Quick("Mes\nmatières", R.drawable.ic_menu_book, Tone.AMBER) { open(TeacherSubjectsActivity::class.java) },
            Quick("Mes\nétudiants", R.drawable.ic_school, Tone.PURPLE) { open(TeacherStudentsActivity::class.java) }
        ).forEach { q ->
            val tile = inflater.inflate(R.layout.item_quick_access, quickRow, false)
            UiKit.styleTile(tile.findViewById(R.id.quickTile), tile.findViewById(R.id.quickIcon), q.icon, q.tone)
            tile.findViewById<TextView>(R.id.quickLabel).text = q.label
            tile.contentDescription = q.label.replace('\n', ' ')
            tile.setOnClickListener { q.action() }
            quickRow.addView(tile)
        }
        content.addView(quickRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = -UiKit.dp(this@TeacherDashboardActivity, 5)
            marginEnd = -UiKit.dp(this@TeacherDashboardActivity, 5)
        })

        // ---- Mes matières ----
        addSection("Mes matières", if (subjects.isNotEmpty()) "Voir tout →" else null) {
            open(TeacherSubjectsActivity::class.java)
        }
        if (subjects.isEmpty()) {
            addEmptyState(
                R.drawable.ic_menu_book,
                "Aucune matière",
                "L'administrateur doit vous assigner une matière, ou créez-en une dans l'onglet Matières."
            )
        } else {
            subjects.take(3).forEach { s ->
                val style = UiKit.subjectStyle(s.name)
                content.addView(UiKit.row(
                    parent = content, title = s.name, subtitle = s.details.ifBlank { null },
                    meta = "${s.supportsCount} support(s) • ${s.sessionsCount} séance(s)",
                    icon = style.icon, tone = style.tone,
                    onClick = { open(TeacherSubjectsActivity::class.java) }
                ))
            }
        }

        // ---- Derniers supports ----
        addSection("Derniers supports", if (supports.isNotEmpty()) "Gérer →" else null) {
            open(TeacherCoursesActivity::class.java)
        }
        if (supports.isEmpty()) {
            addEmptyState(R.drawable.ic_download, "Aucun support publié", "Publiez un PDF pour vos étudiants.")
        } else {
            val subjectNames = subjects.associate { it.id to it.name }
            supports.take(3).forEach { sp ->
                val style = UiKit.subjectStyle(subjectNames[sp.subjectId] ?: sp.title)
                content.addView(UiKit.row(
                    parent = content, title = sp.title,
                    subtitle = subjectNames[sp.subjectId] ?: "Matière inconnue",
                    meta = if (sp.isPublished != false) "Publié" else "Masqué",
                    icon = style.icon, tone = style.tone,
                    onClick = { open(TeacherCoursesActivity::class.java) }
                ))
            }
        }
    }
}
