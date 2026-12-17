package com.example.studentapp.ui

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import com.example.studentapp.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

/** Ligne renvoyée par admin_list_subjects / teacher_my_subjects. */
@Serializable
data class SubjectRow(
    val id: String,
    val name: String,
    val description: String? = null,
    val code: String? = null,
    val level: String? = null,
    val semester: Int? = 1,
    val coefficient: Double? = 1.0,
    @SerialName("teacher_id") val teacherId: String? = null,
    @SerialName("teacher_name") val teacherName: String? = null,
    @SerialName("supports_count") val supportsCount: Long = 0,
    @SerialName("sessions_count") val sessionsCount: Long = 0
) {
    /** « INF201 • L2 • S1 • coef 2 » */
    val details: String
        get() = listOfNotNull(
            code?.takeIf { it.isNotBlank() },
            level?.takeIf { it.isNotBlank() },
            semester?.let { "S$it" },
            coefficient?.let { "coef ${formatNumber(it)}" }
        ).joinToString(" • ")
}

/** Valeurs saisies dans le formulaire. */
data class SubjectInput(
    val name: String,
    val description: String,
    val code: String,
    val level: String,
    val semester: Int,
    val coefficient: Double,
    val teacherId: String?
)

data class TeacherOption(val id: String, val name: String)

fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString()
    else String.format(Locale.FRANCE, "%.1f", value)

object SubjectForm {

    val levels = listOf("L1", "L2", "L3", "M1", "M2")
    private const val NO_TEACHER = "— Non assignée —"

    /**
     * Affiche le formulaire. [teachers] null = champ professeur masqué
     * (cas du professeur qui crée sa propre matière).
     * [onSubmit] renvoie true pour fermer la boîte de dialogue.
     */
    fun show(
        context: Context,
        existing: SubjectRow?,
        teachers: List<TeacherOption>?,
        onSubmit: (SubjectInput, close: () -> Unit) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_subject, null)
        val tilName = view.findViewById<TextInputLayout>(R.id.tilSubjectName)
        val etName = view.findViewById<TextInputEditText>(R.id.etSubjectName)
        val etCode = view.findViewById<TextInputEditText>(R.id.etSubjectCode)
        val etLevel = view.findViewById<AutoCompleteTextView>(R.id.etSubjectLevel)
        val etSemester = view.findViewById<AutoCompleteTextView>(R.id.etSubjectSemester)
        val etCoef = view.findViewById<TextInputEditText>(R.id.etSubjectCoefficient)
        val etTeacher = view.findViewById<AutoCompleteTextView>(R.id.etSubjectTeacher)
        val etDescription = view.findViewById<TextInputEditText>(R.id.etSubjectDescription)

        etLevel.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, levels))
        etSemester.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, listOf("Semestre 1", "Semestre 2")))

        var selectedTeacherId: String? = existing?.teacherId
        if (teachers == null) {
            view.findViewById<View>(R.id.tilSubjectTeacher).visibility = View.GONE
        } else {
            val labels = listOf(NO_TEACHER) + teachers.map { it.name }
            etTeacher.setAdapter(ArrayAdapter(context, android.R.layout.simple_list_item_1, labels))
            etTeacher.setOnItemClickListener { _, _, position, _ ->
                selectedTeacherId = if (position == 0) null else teachers[position - 1].id
            }
            etTeacher.setText(
                teachers.firstOrNull { it.id == existing?.teacherId }?.name ?: NO_TEACHER, false
            )
        }

        etName.setText(existing?.name.orEmpty())
        etCode.setText(existing?.code.orEmpty())
        etLevel.setText(existing?.level ?: "L2", false)
        etSemester.setText("Semestre ${existing?.semester ?: 1}", false)
        etCoef.setText(formatNumber(existing?.coefficient ?: 1.0))
        etDescription.setText(existing?.description.orEmpty())

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(if (existing == null) "Nouvelle matière" else "Modifier la matière")
            .setView(view)
            .setNegativeButton("Annuler", null)
            .setPositiveButton(if (existing == null) "Créer" else "Enregistrer", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text?.toString()?.trim().orEmpty()
                if (name.length < 2) {
                    tilName.error = "Nom obligatoire (2 caractères min.)"
                    return@setOnClickListener
                }
                tilName.error = null
                val coefficient = etCoef.text?.toString()?.replace(',', '.')?.toDoubleOrNull()
                    ?.coerceIn(0.5, 20.0) ?: 1.0
                val semester = if (etSemester.text.toString().endsWith("2")) 2 else 1

                onSubmit(
                    SubjectInput(
                        name = name,
                        description = etDescription.text?.toString()?.trim().orEmpty(),
                        code = etCode.text?.toString()?.trim()?.uppercase().orEmpty(),
                        level = etLevel.text?.toString()?.trim().orEmpty(),
                        semester = semester,
                        coefficient = coefficient,
                        teacherId = selectedTeacherId
                    )
                ) { dialog.dismiss() }
            }
        }
        dialog.show()
    }
}
