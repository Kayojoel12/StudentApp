package com.example.studentapp

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.teacher.TeacherBaseActivity
import com.example.studentapp.teacher.TeacherStudentRow
import com.example.studentapp.ui.SubjectRow
import com.example.studentapp.ui.UiKit
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.datepicker.MaterialDatePicker
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Serializable
data class AttendanceRecord(
    @SerialName("student_id") val studentId: String,
    @SerialName("teacher_id") val teacherId: String,
    @SerialName("subject_id") val subjectId: String,
    @SerialName("attendance_date") val attendanceDate: String,
    val status: String
)

@Serializable
private data class ExistingAttendance(
    @SerialName("student_id") val studentId: String,
    val status: String
)

/** Appel : présent / absent / retard pour chaque étudiant, par matière et par date. */
class TeacherAttendanceActivity : TeacherBaseActivity() {

    override val navKey = "attendance"

    private var subjects = listOf<SubjectRow>()
    private var students = listOf<TeacherStudentRow>()
    private var selectedSubject: SubjectRow? = null
    private var selectedDate: LocalDate = LocalDate.now()
    private val statuses = mutableMapOf<String, String>()
    private var alreadySaved = false
    private var loadJob: Job? = null

    private lateinit var subjectField: AutoCompleteTextView
    private lateinit var dateButton: MaterialButton
    private lateinit var summary: TextView

    private val dateLabel = DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRENCH)

    override fun onScreenCreated(savedInstanceState: Bundle?) {
        UiKit.header(findViewById(R.id.screenHeader), title = "Faire l'appel")

        val controls = LayoutInflater.from(this).inflate(R.layout.view_attendance_controls, topSlot, false)
        topSlot.addView(controls)
        subjectField = controls.findViewById(R.id.attSubject)
        dateButton = controls.findViewById(R.id.attDate)
        summary = controls.findViewById(R.id.attSummary)

        dateButton.setOnClickListener { pickDate() }
        controls.findViewById<TextView>(R.id.attAllPresent).setOnClickListener {
            students.forEach { statuses[it.id] = "present" }
            renderStudents()
        }
        subjectField.setOnItemClickListener { _, _, position, _ ->
            selectedSubject = subjects[position]
            loadExisting()
        }

        showFab("Enregistrer l'appel", R.drawable.ic_check_circle) { save() }
        updateDateLabel()
        reload()
    }

    override fun reload() {
        lifecycleScope.launch {
            setLoading(true)
            try {
                val client = SupabaseClient.client
                subjects = client.postgrest.rpc("teacher_my_subjects").decodeList()
                students = client.from("profiles").select {
                    filter { eq("role", "student"); eq("is_active", true) }
                    order("display_name", Order.ASCENDING)
                }.decodeList()

                if (subjects.isEmpty()) {
                    content.removeAllViews()
                    fab.hide()
                    addEmptyState(
                        R.drawable.ic_menu_book,
                        "Aucune matière",
                        "Créez ou faites-vous assigner une matière avant de faire l'appel."
                    )
                    return@launch
                }

                subjectField.setAdapter(ArrayAdapter(this@TeacherAttendanceActivity,
                    android.R.layout.simple_list_item_1, subjects.map { it.name }))
                val wanted = intent.getStringExtra("SUBJECT_ID")
                selectedSubject = subjects.firstOrNull { it.id == (selectedSubject?.id ?: wanted) } ?: subjects.first()
                subjectField.setText(selectedSubject?.name, false)
                loadExisting()
            } catch (e: Exception) {
                content.removeAllViews()
                addEmptyState(R.drawable.ic_error_circle, "Chargement impossible", friendlyError(e))
            } finally {
                setLoading(false)
            }
        }
    }

    /** Pré-remplit avec l'appel déjà enregistré pour cette matière et cette date. */
    private fun loadExisting() {
        val subject = selectedSubject ?: return
        // Une nouvelle matière/date annule la lecture précédente encore en cours
        loadJob?.cancel()
        fab.hide()
        loadJob = lifecycleScope.launch {
            setLoading(true)
            val result = runCatching {
                SupabaseClient.client.from("attendance").select {
                    filter {
                        eq("subject_id", subject.id)
                        eq("attendance_date", selectedDate.toString())
                    }
                }.decodeList<ExistingAttendance>()
            }
            ensureActive()
            setLoading(false)

            // Sans l'appel existant, enregistrer effacerait les vraies absences
            val existing = result.getOrElse { error ->
                content.removeAllViews()
                summary.text = ""
                addEmptyState(R.drawable.ic_error_circle, "Chargement impossible", friendlyError(error))
                return@launch
            }

            statuses.clear()
            students.forEach { statuses[it.id] = "present" }
            existing.forEach { statuses[it.studentId] = it.status }
            alreadySaved = existing.isNotEmpty()
            fab.text = if (alreadySaved) "Mettre à jour l'appel" else "Enregistrer l'appel"
            fab.show()
            renderStudents()
        }
    }

    private fun renderStudents() {
        content.removeAllViews()
        if (students.isEmpty()) {
            addEmptyState(R.drawable.ic_school, "Aucun étudiant", "Aucun étudiant actif n'est inscrit pour le moment.")
            summary.text = ""
            return
        }
        val inflater = LayoutInflater.from(this)
        students.forEach { student ->
            val card = inflater.inflate(R.layout.item_attendance_student, content, false)
            card.findViewById<TextView>(R.id.attAvatar).text = UiKit.initials(student.name)
            card.findViewById<TextView>(R.id.attName).text = student.name
            card.findViewById<TextView>(R.id.attEmail).text = student.email.orEmpty()

            val present = card.findViewById<MaterialButton>(R.id.attPresent)
            val absent = card.findViewById<MaterialButton>(R.id.attAbsent)
            val late = card.findViewById<MaterialButton>(R.id.attLate)
            styleToggle(present, R.color.green_soft, R.color.green_icon)
            styleToggle(absent, R.color.red_soft, R.color.red_icon)
            styleToggle(late, R.color.amber_soft, R.color.amber_icon)

            val group = card.findViewById<MaterialButtonToggleGroup>(R.id.attToggle)
            group.check(when (statuses[student.id]) {
                "absent" -> R.id.attAbsent
                "late" -> R.id.attLate
                else -> R.id.attPresent
            })
            group.addOnButtonCheckedListener { _, checkedId, isChecked ->
                if (!isChecked) return@addOnButtonCheckedListener
                statuses[student.id] = when (checkedId) {
                    R.id.attAbsent -> "absent"
                    R.id.attLate -> "late"
                    else -> "present"
                }
                updateSummary()
            }
            content.addView(card)
        }
        updateSummary()
    }

    private fun styleToggle(button: MaterialButton, @ColorRes soft: Int, @ColorRes strong: Int) {
        val checked = intArrayOf(android.R.attr.state_checked)
        val default = intArrayOf()
        button.backgroundTintList = ColorStateList(
            arrayOf(checked, default),
            intArrayOf(ContextCompat.getColor(this, soft), ContextCompat.getColor(this, R.color.white))
        )
        val text = ColorStateList(
            arrayOf(checked, default),
            intArrayOf(ContextCompat.getColor(this, strong), ContextCompat.getColor(this, R.color.text_secondary))
        )
        button.setTextColor(text)
        button.strokeColor = ColorStateList(
            arrayOf(checked, default),
            intArrayOf(ContextCompat.getColor(this, strong), ContextCompat.getColor(this, R.color.border_subtle))
        )
    }

    private fun updateSummary() {
        val values = students.map { statuses[it.id] ?: "present" }
        summary.text = "${values.count { it == "present" }} présent(s) • " +
            "${values.count { it == "absent" }} absent(s) • ${values.count { it == "late" }} retard(s)" +
            if (alreadySaved) "\nAppel déjà enregistré pour cette date" else ""
    }

    private fun updateDateLabel() {
        dateButton.text = if (selectedDate == LocalDate.now()) "Aujourd'hui"
        else selectedDate.format(dateLabel).replaceFirstChar { it.uppercase() }
    }

    private fun pickDate() {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText("Date de la séance")
            .setSelection(selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            .build()
        picker.addOnPositiveButtonClickListener { millis ->
            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            if (date.isAfter(LocalDate.now())) {
                toast("Impossible de faire l'appel pour une date future.")
                return@addOnPositiveButtonClickListener
            }
            selectedDate = date
            updateDateLabel()
            loadExisting()
        }
        picker.show(supportFragmentManager, "attendance_date")
    }

    private fun save() {
        val subject = selectedSubject ?: run { toast("Choisissez une matière."); return }
        if (students.isEmpty()) return

        val records = students.map {
            AttendanceRecord(
                studentId = it.id,
                teacherId = teacherId,
                subjectId = subject.id,
                attendanceDate = selectedDate.toString(),
                status = statuses[it.id] ?: "present"
            )
        }
        lifecycleScope.launch {
            setLoading(true)
            fab.isEnabled = false
            try {
                // Un seul relevé par étudiant/matière/jour : on remplace l'existant
                SupabaseClient.client.from("attendance").upsert(records) {
                    onConflict = "student_id,subject_id,attendance_date"
                }
                alreadySaved = true
                fab.text = "Mettre à jour l'appel"
                updateSummary()
                val absents = records.count { it.status == "absent" }
                toast("Appel enregistré pour ${subject.name} ($absents absent(s))")
            } catch (e: Exception) {
                toast(friendlyError(e))
            } finally {
                fab.isEnabled = true
                setLoading(false)
            }
        }
    }
}
