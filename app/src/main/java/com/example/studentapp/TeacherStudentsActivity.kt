package com.example.studentapp

import android.os.Bundle
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.teacher.TeacherBaseActivity
import com.example.studentapp.teacher.TeacherStudentRow
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.launch

/** Liste des étudiants inscrits (lecture seule pour le professeur). */
class TeacherStudentsActivity : TeacherBaseActivity() {

    override val navKey: String? = null // écran secondaire (pas d'onglet dédié)
    private var students = listOf<TeacherStudentRow>()
    private var query = ""

    override fun onScreenCreated(savedInstanceState: Bundle?) {
        UiKit.header(findViewById(R.id.screenHeader), title = "Mes étudiants", onBack = { finish() })

        // Barre de recherche (même style que « Mes cours » côté étudiant)
        val search = LayoutInflater.from(this).inflate(R.layout.view_search_bar, topSlot, false)
        search.findViewById<EditText>(R.id.etSearch).apply {
            hint = "Rechercher un étudiant..."
            doAfterTextChanged {
                query = UiKit.normalize(it?.toString().orEmpty().trim())
                render()
            }
        }
        topSlot.addView(search)
        reload()
    }

    override fun reload() {
        lifecycleScope.launch {
            setLoading(true)
            try {
                students = SupabaseClient.client.from("profiles").select {
                    filter { eq("role", "student") }
                    order("display_name", Order.ASCENDING)
                }.decodeList()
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
        val visible = students.filter {
            query.isEmpty() || UiKit.normalize("${it.name} ${it.email.orEmpty()}").contains(query)
        }
        if (visible.isEmpty()) {
            addEmptyState(
                R.drawable.ic_school,
                if (students.isEmpty()) "Aucun étudiant inscrit" else "Aucun résultat",
                if (students.isEmpty()) "Les étudiants apparaîtront ici après leur inscription." else "Essayez un autre nom."
            )
            return
        }
        addSection("${visible.size} étudiant(s)")
        visible.forEach { s ->
            val row = UiKit.row(
                parent = content,
                title = s.name,
                subtitle = s.email ?: "E-mail non renseigné",
                meta = listOfNotNull(
                    s.department?.takeIf { it.isNotBlank() },
                    s.phone?.takeIf { it.isNotBlank() },
                    if (s.isActive) null else "Compte désactivé"
                ).joinToString(" • ").ifBlank { null },
                icon = R.drawable.ic_person,
                tone = if (s.isActive) Tone.BLUE else Tone.RED,
                chevron = false
            )
            if (!s.isActive) {
                row.findViewById<TextView>(R.id.rowMeta)
                    .setTextColor(ContextCompat.getColor(this, R.color.red_icon))
            }
            content.addView(row)
        }
    }
}
