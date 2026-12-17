package com.example.studentapp.teacher

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import com.example.studentapp.LoginActivity
import com.example.studentapp.R
import com.example.studentapp.SupabaseClient
import com.example.studentapp.TeacherBottomNavigation
import com.example.studentapp.ui.UiKit
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import io.github.jan.supabase.auth.auth
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ===================== MODÈLES =====================

@Serializable
data class TeacherSupportRow(
    val id: String,
    val title: String,
    val description: String? = null,
    @SerialName("file_path") val filePath: String,
    @SerialName("subject_id") val subjectId: String? = null,
    @SerialName("teacher_id") val teacherId: String,
    @SerialName("is_published") val isPublished: Boolean? = true,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class TeacherStudentRow(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val department: String? = null,
    @SerialName("is_active") val isActive: Boolean = true
) {
    val name: String
        get() = displayName?.takeIf { it.isNotBlank() } ?: UiKit.nameFromEmail(email)
}

@Serializable
data class TeacherProfileRow(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val specialty: String? = null,
    val department: String? = null,
    val bio: String? = null,
    @SerialName("is_active") val isActive: Boolean = true
)

// ===================== BASE =====================

/**
 * Base des écrans professeur : gabarit commun (vagues, en-tête, contenu
 * défilant, bouton flottant, barre de navigation) + utilitaires.
 */
abstract class TeacherBaseActivity : AppCompatActivity() {

    protected lateinit var teacherId: String
    protected lateinit var content: LinearLayout
    protected lateinit var topSlot: LinearLayout
    protected lateinit var fab: ExtendedFloatingActionButton
    private lateinit var progress: View

    /** Clé de l'onglet actif dans la barre du bas (home, subjects, courses, attendance, profile). */
    protected abstract val navKey: String?

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        teacherId = intent.getStringExtra("USER_ID")?.takeIf { it.isNotBlank() }
            ?: SupabaseClient.client.auth.currentUserOrNull()?.id.orEmpty()

        if (teacherId.isBlank()) {
            Toast.makeText(this, "Session professeur expirée. Reconnectez-vous.", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
            return
        }

        setContentView(R.layout.activity_teacher_screen)
        content = findViewById(R.id.teacherContent)
        topSlot = findViewById(R.id.teacherTopSlot)
        fab = findViewById(R.id.teacherFab)
        progress = findViewById(R.id.teacherProgress)

        navKey?.let { key ->
            findViewById<FrameLayout>(R.id.teacherNavSlot)
                .addView(TeacherBottomNavigation.create(this, key, teacherId))
        }

        onScreenCreated(savedInstanceState)
    }

    /** Remplace onCreate pour les écrans : la mise en page est prête. */
    protected abstract fun onScreenCreated(savedInstanceState: Bundle?)

    /** Recharge les données (appelé au retour sur l'écran). */
    protected open fun reload() = Unit

    override fun onRestart() {
        super.onRestart()
        if (::content.isInitialized) reload()
    }

    // ---------- Utilitaires d'affichage ----------

    protected fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
    }

    protected fun showFab(label: String, @DrawableRes icon: Int, onClick: () -> Unit) {
        fab.text = label
        fab.setIconResource(icon)
        fab.visibility = View.VISIBLE
        fab.setOnClickListener { onClick() }
    }

    protected fun addSection(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
        val view = LayoutInflater.from(this).inflate(R.layout.view_section_title, content, false)
        view.findViewById<TextView>(R.id.sectionTitle).text = title
        view.findViewById<TextView>(R.id.sectionAction).apply {
            if (action != null) {
                text = action
                visibility = View.VISIBLE
                setOnClickListener { onAction?.invoke() }
            }
        }
        content.addView(view)
    }

    protected fun addEmptyState(@DrawableRes icon: Int, title: String, message: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.view_empty_state, content, false)
        view.findViewById<ImageView>(R.id.emptyIcon).setImageResource(icon)
        view.findViewById<TextView>(R.id.emptyTitle).text = title
        view.findViewById<TextView>(R.id.emptyMessage).text = message
        content.addView(view)
    }

    protected fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    /** Ouvre un autre écran professeur en transmettant l'identifiant. */
    protected fun open(destination: Class<*>, extras: Intent.() -> Unit = {}) {
        startActivity(Intent(this, destination).apply {
            putExtra("USER_ID", teacherId)
            extras()
        })
    }

    /** Message d'erreur lisible à partir d'une exception Supabase. */
    protected fun friendlyError(e: Throwable): String {
        val msg = e.message.orEmpty()
        Regex("\"message\"\\s*:\\s*\"([^\"]+)\"").find(msg)?.groupValues?.get(1)?.let { return it }
        return when {
            "Unable to resolve host" in msg || "timeout" in msg.lowercase() -> "Pas de connexion Internet."
            "PGRST202" in msg || "Could not find the function" in msg ->
                "Fonction Supabase manquante : exécutez le script 02_subjects_setup.sql."
            "42501" in msg || "row-level security" in msg -> "Action non autorisée pour votre compte."
            "foreign key" in msg.lowercase() -> "Élément encore utilisé ailleurs : suppression impossible."
            else -> msg.lineSequence().firstOrNull()?.take(160) ?: "Erreur inconnue"
        }
    }
}
