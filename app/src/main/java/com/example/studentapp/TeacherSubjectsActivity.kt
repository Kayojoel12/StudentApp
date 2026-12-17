package com.example.studentapp

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.teacher.TeacherBaseActivity
import com.example.studentapp.ui.SubjectForm
import com.example.studentapp.ui.SubjectInput
import com.example.studentapp.ui.SubjectRow
import com.example.studentapp.ui.UiKit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class SubjectWrite(
    val name: String,
    val description: String?,
    val code: String?,
    val level: String?,
    val semester: Int,
    val coefficient: Double,
    @SerialName("teacher_id") val teacherId: String
)

/** Liste et gestion des matières du professeur connecté. */
class TeacherSubjectsActivity : TeacherBaseActivity() {

    override val navKey = "subjects"
    private var subjects = listOf<SubjectRow>()

    override fun onScreenCreated(savedInstanceState: Bundle?) {
        UiKit.header(findViewById(R.id.screenHeader), title = "Mes matières")
        showFab("Nouvelle matière", R.drawable.ic_add) { showForm(null) }
        reload()
    }

    override fun reload() {
        lifecycleScope.launch {
            setLoading(true)
            try {
                subjects = SupabaseClient.client.postgrest.rpc("teacher_my_subjects").decodeList()
                render()
            } catch (e: Exception) {
                content.removeAllViews()
                addEmptyState(R.drawable.ic_error_circle, "Chargement impossible", friendlyError(e))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun render() {
        content.removeAllViews()
        if (subjects.isEmpty()) {
            addEmptyState(
                R.drawable.ic_menu_book,
                "Aucune matière pour le moment",
                "Créez votre première matière avec le bouton « Nouvelle matière », ou demandez à l'administrateur de vous en assigner une."
            )
            return
        }
        addSection("${subjects.size} matière(s)")
        subjects.forEach { s ->
            val style = UiKit.subjectStyle(s.name)
            content.addView(UiKit.row(
                parent = content,
                title = s.name,
                subtitle = s.description?.takeIf { it.isNotBlank() },
                meta = listOf(s.details, "${s.supportsCount} support(s)", "${s.sessionsCount} séance(s)")
                    .filter { it.isNotBlank() }.joinToString(" • "),
                icon = style.icon,
                tone = style.tone,
                onClick = { showActions(s) }
            ))
        }
    }

    private fun showActions(subject: SubjectRow) {
        val actions = listOf<Pair<String, () -> Unit>>(
            "Faire l'appel" to {
                open(TeacherAttendanceActivity::class.java) { putExtra("SUBJECT_ID", subject.id) }
            },
            "Ajouter un support" to {
                open(AddSupportActivity::class.java) { putExtra("SUBJECT_ID", subject.id) }
            },
            "Voir les supports" to {
                open(TeacherCoursesActivity::class.java) { putExtra("SUBJECT_ID", subject.id) }
            },
            "Modifier" to { showForm(subject) },
            "Supprimer" to { confirmDelete(subject) }
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(subject.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun showForm(existing: SubjectRow?) {
        SubjectForm.show(this, existing, teachers = null) { input, close ->
            save(existing, input, close)
        }
    }

    private fun save(existing: SubjectRow?, input: SubjectInput, close: () -> Unit) {
        if (existing == null && subjects.any { it.name.equals(input.name, true) && (it.level ?: "") == input.level }) {
            toast("Vous avez déjà la matière « ${input.name} » pour ce niveau.")
            return
        }
        val body = SubjectWrite(
            name = input.name,
            description = input.description.ifBlank { null },
            code = input.code.ifBlank { null },
            level = input.level.ifBlank { null },
            semester = input.semester,
            coefficient = input.coefficient,
            teacherId = teacherId
        )
        lifecycleScope.launch {
            setLoading(true)
            try {
                val table = SupabaseClient.client.from("subjects")
                if (existing == null) {
                    table.insert(body)
                } else {
                    table.update(body) { filter { eq("id", existing.id) } }
                }
                toast(if (existing == null) "Matière « ${input.name} » créée" else "Matière mise à jour")
                close()
                reload()
            } catch (e: Exception) {
                toast(friendlyError(e))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun confirmDelete(subject: SubjectRow) {
        if (subject.supportsCount > 0) {
            toast("« ${subject.name} » contient ${subject.supportsCount} support(s). Supprimez-les d'abord dans l'onglet Supports.")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Supprimer « ${subject.name} » ?")
            .setMessage("Cette action est irréversible.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Supprimer") { _, _ ->
                lifecycleScope.launch {
                    setLoading(true)
                    try {
                        SupabaseClient.client.from("subjects").delete {
                            filter { eq("id", subject.id); eq("teacher_id", teacherId) }
                        }
                        toast("Matière supprimée")
                        reload()
                    } catch (e: Exception) {
                        toast(friendlyError(e))
                    } finally {
                        setLoading(false)
                    }
                }
            }
            .show()
    }
}
