package com.example.studentapp

import android.content.Intent
import android.os.Bundle
import android.widget.HorizontalScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.teacher.TeacherBaseActivity
import com.example.studentapp.teacher.TeacherSupportRow
import com.example.studentapp.ui.SubjectRow
import com.example.studentapp.ui.UiKit
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
private data class PublishUpdate(@SerialName("is_published") val isPublished: Boolean)

/** Supports de cours (PDF) publiés par le professeur. */
class TeacherCoursesActivity : TeacherBaseActivity() {

    override val navKey = "courses"

    private var supports = listOf<TeacherSupportRow>()
    private var subjects = listOf<SubjectRow>()
    private var filterSubjectId: String? = null
    private lateinit var chips: ChipGroup

    override fun onScreenCreated(savedInstanceState: Bundle?) {
        UiKit.header(findViewById(R.id.screenHeader), title = "Mes supports")
        filterSubjectId = intent.getStringExtra("SUBJECT_ID")

        chips = ChipGroup(this).apply { isSingleSelection = true; isSingleLine = true }
        topSlot.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        })

        showFab("Ajouter un support", R.drawable.ic_add) {
            open(AddSupportActivity::class.java) { filterSubjectId?.let { putExtra("SUBJECT_ID", it) } }
        }
        reload()
    }

    override fun reload() {
        lifecycleScope.launch {
            setLoading(true)
            try {
                val client = SupabaseClient.client
                subjects = runCatching { client.postgrest.rpc("teacher_my_subjects").decodeList<SubjectRow>() }
                    .getOrDefault(emptyList())
                supports = client.from("supports").select {
                    filter { eq("teacher_id", teacherId) }
                    order("created_at", Order.DESCENDING)
                }.decodeList()
                renderChips()
                render()
            } catch (e: Exception) {
                content.removeAllViews()
                addEmptyState(R.drawable.ic_error_circle, "Chargement impossible", friendlyError(e))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun renderChips() {
        chips.removeAllViews()
        fun chip(label: String, id: String?) = Chip(this).apply {
            text = label
            isCheckable = true
            isChecked = filterSubjectId == id
            chipBackgroundColor = ContextCompat.getColorStateList(context, R.color.chip_filter_bg)
            setTextColor(ContextCompat.getColorStateList(context, R.color.chip_filter_text))
            chipStrokeWidth = 0f
            isCheckedIconVisible = false
            setOnClickListener {
                filterSubjectId = id
                renderChips()
                render()
            }
        }
        chips.addView(chip("Tous (${supports.size})", null))
        subjects.forEach { s ->
            chips.addView(chip("${s.name} (${supports.count { it.subjectId == s.id }})", s.id))
        }
    }

    private fun render() {
        content.removeAllViews()
        val names = subjects.associate { it.id to it.name }
        val visible = supports.filter { filterSubjectId == null || it.subjectId == filterSubjectId }

        if (visible.isEmpty()) {
            addEmptyState(R.drawable.ic_download, "Aucun support", "Publiez un PDF avec le bouton « Ajouter un support ».")
            return
        }
        visible.forEach { sp ->
            val subjectName = names[sp.subjectId] ?: "Matière inconnue"
            val style = UiKit.subjectStyle(subjectName)
            val published = sp.isPublished != false
            val row = UiKit.row(
                parent = content,
                title = sp.title,
                subtitle = subjectName,
                meta = (if (published) "Publié" else "Masqué aux étudiants") +
                    (sp.createdAt?.take(10)?.let { " • ${it.split('-').reversed().joinToString("/")}" } ?: ""),
                icon = style.icon,
                tone = style.tone,
                onClick = { showActions(sp) }
            )
            row.findViewById<TextView>(R.id.rowMeta).setTextColor(
                ContextCompat.getColor(this, if (published) R.color.green_icon else R.color.amber_icon)
            )
            content.addView(row)
        }
    }

    private fun showActions(support: TeacherSupportRow) {
        val published = support.isPublished != false
        val actions = listOf<Pair<String, () -> Unit>>(
            "Ouvrir le PDF" to { openPdf(support) },
            (if (published) "Masquer aux étudiants" else "Publier aux étudiants") to { togglePublish(support) },
            "Supprimer" to { confirmDelete(support) }
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(support.title)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun openPdf(support: TeacherSupportRow) {
        lifecycleScope.launch {
            setLoading(true)
            try {
                val bytes = withContext(Dispatchers.IO) {
                    SupabaseClient.client.storage.from("course-supports").downloadAuthenticated(support.filePath)
                }
                val file = withContext(Dispatchers.IO) {
                    File(cacheDir, "course_supports").apply { mkdirs() }
                        .let { File(it, "${support.id.replace("-", "")}.pdf") }
                        .apply { writeBytes(bytes) }
                }
                val uri = FileProvider.getUriForFile(this@TeacherCoursesActivity, "$packageName.fileprovider", file)
                startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/pdf")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Ouvrir le support"
                ))
            } catch (e: Exception) {
                toast("PDF indisponible : ${friendlyError(e)}")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun togglePublish(support: TeacherSupportRow) {
        val newValue = support.isPublished == false
        lifecycleScope.launch {
            setLoading(true)
            try {
                SupabaseClient.client.from("supports").update(PublishUpdate(newValue)) {
                    filter { eq("id", support.id); eq("teacher_id", teacherId) }
                }
                toast(if (newValue) "Support visible par les étudiants" else "Support masqué")
                reload()
            } catch (e: Exception) {
                toast(friendlyError(e))
            } finally {
                setLoading(false)
            }
        }
    }

    private fun confirmDelete(support: TeacherSupportRow) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Supprimer « ${support.title} » ?")
            .setMessage("Le fichier PDF sera supprimé définitivement et ne sera plus accessible aux étudiants.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Supprimer") { _, _ ->
                lifecycleScope.launch {
                    setLoading(true)
                    try {
                        SupabaseClient.client.from("supports").delete {
                            filter { eq("id", support.id); eq("teacher_id", teacherId) }
                        }
                        // Le fichier : on ignore une éventuelle erreur (déjà supprimé, etc.)
                        runCatching {
                            SupabaseClient.client.storage.from("course-supports").delete(support.filePath)
                        }
                        toast("Support supprimé")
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
