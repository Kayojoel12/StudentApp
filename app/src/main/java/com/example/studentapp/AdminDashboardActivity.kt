package com.example.studentapp

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class AdminStats(
    val students: Int = 0,
    val teachers: Int = 0,
    val admins: Int = 0,
    val inactive: Int = 0,
    val subjects: Int = 0,
    val supports: Int = 0
)

@Serializable
data class AdminUser(
    val id: String,
    val email: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val role: String = "student",
    @SerialName("is_active") val isActive: Boolean = true,
    val department: String? = null,
    val specialty: String? = null,
    val phone: String? = null,
    @SerialName("created_at") val createdAt: String? = null
) {
    val name: String get() = displayName?.takeIf { it.isNotBlank() } ?: UiKit.nameFromEmail(email)
}

/**
 * Nom de l'Edge Function d'administration sur Supabase (code : supabase/functions/admin-users).
 * Supabase l'a déployée sous le nom « bright-task » : changer ici si elle est renommée.
 */
private const val ADMIN_FUNCTION = "bright-task"

class AdminDashboardActivity : AppCompatActivity() {

    private var currentRole = "teacher"
    private var searchJob: Job? = null
    private var myId: String? = null

    private lateinit var usersContainer: LinearLayout
    private lateinit var tvStatus: TextView
    private lateinit var progress: LinearProgressIndicator
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_dashboard)

        usersContainer = findViewById(R.id.usersContainer)
        tvStatus = findViewById(R.id.tvUsersStatus)
        progress = findViewById(R.id.progressUsers)
        etSearch = findViewById(R.id.etSearchUsers)

        val currentUser = SupabaseClient.client.auth.currentUserOrNull()
        myId = currentUser?.id
        findViewById<TextView>(R.id.tvAdminEmail).text =
            currentUser?.email ?: intent.getStringExtra("USER_EMAIL") ?: "Administrateur"

        setupTabs()
        etSearch.doAfterTextChanged {
            searchJob?.cancel()
            searchJob = lifecycleScope.launch {
                delay(350) // évite une requête à chaque lettre
                loadUsers()
            }
        }

        findViewById<View>(R.id.btnRefresh).setOnClickListener { refreshAll() }
        findViewById<View>(R.id.btnLogout).setOnClickListener { confirmLogout() }
        findViewById<View>(R.id.fabAddTeacher).setOnClickListener {
            if (currentRole == "subjects") showSubjectDialog(null) else showTeacherDialog(null)
        }

        refreshAll()
    }

    // ================= CHARGEMENT =================

    private fun refreshAll() {
        loadStats()
        loadUsers()
    }

    private fun loadStats() {
        lifecycleScope.launch {
            val stats = runCatching {
                SupabaseClient.client.postgrest.rpc("admin_stats").decodeAs<AdminStats>()
            }.getOrNull()
            renderStats(stats)
        }
    }

    private fun renderStats(stats: AdminStats?) {
        data class Stat(val label: String, val value: Int?, @DrawableRes val icon: Int, val tone: Tone)

        val items = listOf(
            Stat("Étudiants", stats?.students, R.drawable.ic_school, Tone.BLUE),
            Stat("Professeurs", stats?.teachers, R.drawable.ic_person, Tone.GREEN),
            Stat("Matières", stats?.subjects, R.drawable.ic_menu_book, Tone.AMBER),
            Stat("Supports", stats?.supports, R.drawable.ic_download, Tone.PURPLE)
        )
        val grid = findViewById<GridLayout>(R.id.gridStats)
        grid.removeAllViews()
        val inflater = LayoutInflater.from(this)
        items.forEach { stat ->
            val card = inflater.inflate(R.layout.item_admin_stat, grid, false)
            UiKit.styleTile(card.findViewById(R.id.statTile), card.findViewById(R.id.statIcon), stat.icon, stat.tone)
            card.findViewById<TextView>(R.id.statValue).text = stat.value?.toString() ?: "—"
            card.findViewById<TextView>(R.id.statLabel).text = stat.label
            grid.addView(card)
        }

        if (stats == null) {
            tvStatus.text = "Statistiques indisponibles : exécutez le script SQL admin sur Supabase."
        }
    }

    private fun loadUsers() {
        if (currentRole == "subjects") {
            loadSubjects()
            return
        }
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            try {
                val users = SupabaseClient.client.postgrest.rpc(
                    "admin_list_users",
                    buildJsonObject {
                        put("p_role", currentRole)
                        put("p_search", etSearch.text?.toString()?.trim().orEmpty())
                    }
                ).decodeList<AdminUser>()
                renderUsers(users)
            } catch (e: Exception) {
                usersContainer.removeAllViews()
                tvStatus.text = "Impossible de charger la liste. " + friendlyError(e)
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun renderUsers(users: List<AdminUser>) {
        usersContainer.removeAllViews()
        val label = if (currentRole == "teacher") "professeur(s)" else "étudiant(s)"
        val inactive = users.count { !it.isActive }
        tvStatus.text = buildString {
            append("${users.size} $label")
            if (inactive > 0) append(" • $inactive désactivé(s)")
        }

        val inflater = LayoutInflater.from(this)
        users.forEach { user ->
            val row = inflater.inflate(R.layout.item_admin_user, usersContainer, false)
            val tone = if (user.role == "teacher") Tone.GREEN else Tone.BLUE

            row.findViewById<TextView>(R.id.userAvatar).apply {
                text = UiKit.initials(user.name)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, tone.soft))
                setTextColor(ContextCompat.getColor(context, tone.strong))
            }
            row.findViewById<TextView>(R.id.userName).text = user.name
            row.findViewById<TextView>(R.id.userEmail).text = user.email ?: "—"
            row.findViewById<TextView>(R.id.userMeta).apply {
                val meta = listOfNotNull(
                    user.department?.takeIf { it.isNotBlank() },
                    user.specialty?.takeIf { it.isNotBlank() },
                    user.phone?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                text = meta
                visibility = if (meta.isEmpty()) View.GONE else View.VISIBLE
            }
            row.findViewById<TextView>(R.id.userStatus).apply {
                text = if (user.isActive) "Actif" else "Inactif"
                val t = if (user.isActive) Tone.GREEN else Tone.RED
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, t.soft))
                setTextColor(ContextCompat.getColor(context, t.strong))
            }
            row.alpha = if (user.isActive) 1f else 0.7f

            val openActions = { showUserActions(user) }
            row.setOnClickListener { openActions() }
            row.findViewById<ImageView>(R.id.userMore).setOnClickListener { openActions() }
            usersContainer.addView(row)
        }
    }

    private fun setupTabs() {
        val tabs = findViewById<TabLayout>(R.id.tabsUsers)
        tabs.addTab(tabs.newTab().setText("Professeurs").setTag("teacher"))
        tabs.addTab(tabs.newTab().setText("Étudiants").setTag("student"))
        tabs.addTab(tabs.newTab().setText("Matières").setTag("subjects"))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                currentRole = tab.tag as String
                val fab = findViewById<com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton>(R.id.fabAddTeacher)
                if (currentRole == "subjects") {
                    fab.text = "Ajouter une matière"
                    fab.setIconResource(R.drawable.ic_add)
                    etSearch.hint = "Rechercher une matière, un code, un prof..."
                } else {
                    fab.text = "Ajouter un professeur"
                    fab.setIconResource(R.drawable.ic_person_add)
                    etSearch.hint = "Rechercher par nom ou e-mail..."
                }
                fab.show()
                loadUsers()
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
    }

    // ================= MATIÈRES =================

    private fun loadSubjects() {
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            try {
                val subjects = SupabaseClient.client.postgrest.rpc(
                    "admin_list_subjects",
                    buildJsonObject { put("p_search", etSearch.text?.toString()?.trim().orEmpty()) }
                ).decodeList<com.example.studentapp.ui.SubjectRow>()
                renderSubjects(subjects)
            } catch (e: Exception) {
                usersContainer.removeAllViews()
                tvStatus.text = "Impossible de charger les matières. " +
                    if ("PGRST202" in e.message.orEmpty() || "Could not find" in e.message.orEmpty())
                        "Exécutez le script 02_subjects_setup.sql sur Supabase."
                    else friendlyError(e)
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun renderSubjects(subjects: List<com.example.studentapp.ui.SubjectRow>) {
        usersContainer.removeAllViews()
        val unassigned = subjects.count { it.teacherId == null }
        tvStatus.text = buildString {
            append("${subjects.size} matière(s)")
            if (unassigned > 0) append(" • $unassigned sans professeur")
        }
        if (subjects.isEmpty()) return

        subjects.forEach { subject ->
            val style = UiKit.subjectStyle(subject.name)
            val teacher = subject.teacherName?.let { "Enseignant : $it" } ?: "Aucun professeur assigné"
            val row = UiKit.row(
                parent = usersContainer,
                title = subject.name,
                subtitle = teacher,
                meta = listOf(subject.details, "${subject.supportsCount} support(s)")
                    .filter { it.isNotBlank() }.joinToString(" • "),
                icon = style.icon,
                tone = style.tone,
                onClick = { showSubjectActions(subject) }
            )
            if (subject.teacherId == null) {
                row.findViewById<TextView>(R.id.rowSubtitle)
                    .setTextColor(ContextCompat.getColor(this, R.color.amber_icon))
            }
            usersContainer.addView(row)
        }
    }

    private fun showSubjectActions(subject: com.example.studentapp.ui.SubjectRow) {
        val actions = listOf<Pair<String, () -> Unit>>(
            "Modifier" to { showSubjectDialog(subject) },
            "Assigner un professeur" to { showAssignDialog(subject) },
            "Supprimer la matière" to {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Supprimer « ${subject.name} » ?")
                    .setMessage(
                        if (subject.supportsCount > 0)
                            "Cette matière contient ${subject.supportsCount} support(s) : la suppression sera refusée tant qu'ils existent."
                        else "Les relevés de présence de cette matière seront aussi supprimés. Action irréversible."
                    )
                    .setNegativeButton("Annuler", null)
                    .setPositiveButton("Supprimer") { _, _ ->
                        callRpc(
                            "admin_delete_subject",
                            buildJsonObject { put("p_subject_id", subject.id) },
                            "Matière supprimée"
                        )
                    }
                    .show()
            }
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(subject.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton("Fermer", null)
            .show()
    }

    /** Liste des professeurs actifs pour les formulaires. */
    private suspend fun fetchTeachers(): List<com.example.studentapp.ui.TeacherOption> =
        SupabaseClient.client.postgrest.rpc(
            "admin_list_users",
            buildJsonObject { put("p_role", "teacher"); put("p_search", "") }
        ).decodeList<AdminUser>()
            .filter { it.isActive }
            .map { com.example.studentapp.ui.TeacherOption(it.id, it.name) }

    private fun showSubjectDialog(existing: com.example.studentapp.ui.SubjectRow?) {
        lifecycleScope.launch {
            val teachers = runCatching { fetchTeachers() }.getOrElse {
                toast(friendlyError(it as Exception)); return@launch
            }
            com.example.studentapp.ui.SubjectForm.show(this@AdminDashboardActivity, existing, teachers) { input, close ->
                callRpc(
                    "admin_save_subject",
                    buildJsonObject {
                        existing?.let { put("p_id", it.id) }
                        put("p_name", input.name)
                        put("p_description", input.description)
                        put("p_code", input.code)
                        put("p_level", input.level)
                        put("p_semester", input.semester)
                        put("p_coefficient", input.coefficient)
                        input.teacherId?.let { put("p_teacher_id", it) }
                    },
                    if (existing == null) "Matière « ${input.name} » créée" else "Matière mise à jour",
                    onSuccess = close
                )
            }
        }
    }

    private fun showAssignDialog(subject: com.example.studentapp.ui.SubjectRow) {
        lifecycleScope.launch {
            val teachers = runCatching { fetchTeachers() }.getOrElse {
                toast(friendlyError(it as Exception)); return@launch
            }
            if (teachers.isEmpty()) {
                toast("Aucun professeur actif. Ajoutez d'abord un professeur.")
                return@launch
            }
            val labels = (listOf("— Retirer le professeur —") + teachers.map { it.name }).toTypedArray()
            val checked = teachers.indexOfFirst { it.id == subject.teacherId }.let { if (it < 0) 0 else it + 1 }
            MaterialAlertDialogBuilder(this@AdminDashboardActivity)
                .setTitle("Professeur de « ${subject.name} »")
                .setSingleChoiceItems(labels, checked) { dialog, which ->
                    dialog.dismiss()
                    val teacher = teachers.getOrNull(which - 1)
                    callRpc(
                        "admin_assign_subject",
                        buildJsonObject {
                            put("p_subject_id", subject.id)
                            put("p_teacher_id", teacher?.id)
                        },
                        teacher?.let { "Matière assignée à ${it.name}" } ?: "Professeur retiré"
                    )
                }
                .setNegativeButton("Annuler", null)
                .show()
        }
    }

    // ================= ACTIONS SUR UN COMPTE =================

    private fun showUserActions(user: AdminUser) {
        val isMe = user.id == myId
        val actions = mutableListOf<Pair<String, () -> Unit>>()

        if (user.role == "teacher") {
            actions += "Modifier les informations" to { showTeacherDialog(user) }
        }
        actions += "Définir un nouveau mot de passe" to { showResetPasswordDialog(user) }
        if (!isMe) {
            actions += (if (user.isActive) "Désactiver le compte" else "Réactiver le compte") to {
                callRpc(
                    "admin_set_active",
                    buildJsonObject { put("p_user_id", user.id); put("p_active", !user.isActive) },
                    if (user.isActive) "Compte désactivé" else "Compte réactivé"
                )
            }
            when (user.role) {
                "student" -> actions += "Promouvoir en professeur" to {
                    confirm("Promouvoir ${user.name} ?", "Ce compte aura accès à l'espace professeur.") {
                        setRole(user, "teacher", "${user.name} est maintenant professeur")
                    }
                }
                "teacher" -> actions += "Repasser en étudiant" to {
                    confirm("Retirer le rôle professeur ?", "${user.name} n'aura plus accès à l'espace professeur.") {
                        setRole(user, "student", "${user.name} est maintenant étudiant")
                    }
                }
            }
            if (user.role != "admin") {
                actions += "Supprimer le compte" to { confirmDelete(user) }
            }
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(user.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun setRole(user: AdminUser, role: String, success: String) = callRpc(
        "admin_set_role",
        buildJsonObject { put("p_user_id", user.id); put("p_role", role) },
        success
    )

    private fun confirmDelete(user: AdminUser) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Supprimer ${user.name} ?")
            .setMessage(
                "Le compte ${user.email ?: ""} sera définitivement supprimé et ne pourra plus se connecter.\n\n" +
                    "Cette action est irréversible. Pour suspendre temporairement l'accès, préférez « Désactiver »."
            )
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Supprimer") { _, _ ->
                callFunction(
                    buildJsonObject { put("action", "delete_user"); put("user_id", user.id) },
                    "Compte supprimé"
                )
            }
            .show()
            .getButton(android.app.AlertDialog.BUTTON_POSITIVE)
            ?.setTextColor(ContextCompat.getColor(this, R.color.red_icon))
    }

    // ================= FORMULAIRES =================

    /** Ajout (user == null) ou modification d'un professeur. */
    private fun showTeacherDialog(user: AdminUser?) {
        val view = layoutInflater.inflate(R.layout.dialog_add_teacher, null)
        val tilName = view.findViewById<TextInputLayout>(R.id.tilTeacherName)
        val tilEmail = view.findViewById<TextInputLayout>(R.id.tilTeacherEmail)
        val tilPassword = view.findViewById<TextInputLayout>(R.id.tilTeacherPassword)
        val etName = view.findViewById<TextInputEditText>(R.id.etTeacherName)
        val etEmail = view.findViewById<TextInputEditText>(R.id.etTeacherEmail)
        val etPassword = view.findViewById<TextInputEditText>(R.id.etTeacherPassword)
        val etDepartment = view.findViewById<TextInputEditText>(R.id.etTeacherDepartment)
        val etSpecialty = view.findViewById<TextInputEditText>(R.id.etTeacherSpecialty)
        val etPhone = view.findViewById<TextInputEditText>(R.id.etTeacherPhone)

        if (user != null) {
            tilEmail.visibility = View.GONE
            tilPassword.visibility = View.GONE
            etName.setText(user.name)
            etDepartment.setText(user.department.orEmpty())
            etSpecialty.setText(user.specialty.orEmpty())
            etPhone.setText(user.phone.orEmpty())
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (user == null) "Nouveau professeur" else "Modifier le professeur")
            .setView(view)
            .setNegativeButton("Annuler", null)
            .setPositiveButton(if (user == null) "Créer le compte" else "Enregistrer", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text?.toString()?.trim().orEmpty()
                val email = etEmail.text?.toString()?.trim().orEmpty()
                val password = etPassword.text?.toString().orEmpty()

                tilName.error = if (name.isEmpty()) "Nom obligatoire" else null
                if (user == null) {
                    tilEmail.error = if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) "E-mail invalide" else null
                    tilPassword.error = if (password.length < 8) "8 caractères minimum" else null
                }
                if (tilName.error != null || tilEmail.error != null || tilPassword.error != null) {
                    return@setOnClickListener
                }

                val department = etDepartment.text?.toString()?.trim().orEmpty()
                val specialty = etSpecialty.text?.toString()?.trim().orEmpty()
                val phone = etPhone.text?.toString()?.trim().orEmpty()

                if (user == null) {
                    callFunction(
                        buildJsonObject {
                            put("action", "create_teacher")
                            put("email", email)
                            put("password", password)
                            put("display_name", name)
                            put("department", department)
                            put("specialty", specialty)
                            put("phone", phone)
                        },
                        "Professeur $name ajouté"
                    ) { dialog.dismiss() }
                } else {
                    callRpc(
                        "admin_update_profile",
                        buildJsonObject {
                            put("p_user_id", user.id)
                            put("p_display_name", name)
                            put("p_department", department)
                            put("p_specialty", specialty)
                            put("p_phone", phone)
                        },
                        "Informations mises à jour"
                    ) { dialog.dismiss() }
                }
            }
        }
        dialog.show()
    }

    private fun showResetPasswordDialog(user: AdminUser) {
        val til = TextInputLayout(this).apply {
            hint = "Nouveau mot de passe (8 caractères min.)"
            endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            val pad = UiKit.dp(context, 24)
            setPadding(pad, UiKit.dp(context, 8), pad, 0)
        }
        val et = TextInputEditText(til.context).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        til.addView(et)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Mot de passe de ${user.name}")
            .setView(til)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Valider", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val password = et.text?.toString().orEmpty()
                if (password.length < 8) {
                    til.error = "8 caractères minimum"
                    return@setOnClickListener
                }
                callFunction(
                    buildJsonObject {
                        put("action", "reset_password")
                        put("user_id", user.id)
                        put("password", password)
                    },
                    "Mot de passe modifié"
                ) { dialog.dismiss() }
            }
        }
        dialog.show()
    }

    // ================= APPELS SUPABASE =================

    private fun callRpc(
        function: String,
        params: kotlinx.serialization.json.JsonObject,
        success: String,
        onSuccess: () -> Unit = {}
    ) {
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            try {
                SupabaseClient.client.postgrest.rpc(function, params)
                toast(success)
                onSuccess()
                refreshAll()
            } catch (e: Exception) {
                toast(friendlyError(e))
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun callFunction(
        body: kotlinx.serialization.json.JsonObject,
        success: String,
        onSuccess: () -> Unit = {}
    ) {
        lifecycleScope.launch {
            progress.visibility = View.VISIBLE
            try {
                val response = SupabaseClient.client.functions.invoke(ADMIN_FUNCTION, body)
                val text = response.bodyAsText()
                if (response.status.value !in 200..299) {
                    toast(extractError(text) ?: "Erreur ${response.status.value}")
                    return@launch
                }
                toast(success)
                onSuccess()
                refreshAll()
            } catch (e: Exception) {
                toast(friendlyError(e))
            } finally {
                progress.visibility = View.GONE
            }
        }
    }

    private fun extractError(text: String?): String? =
        text?.let { Regex("\"error\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) }

    private fun friendlyError(e: Exception): String {
        val message = e.message.orEmpty()
        extractError(message)?.let { return it }
        return when {
            "Accès réservé" in message || "42501" in message -> "Accès réservé aux administrateurs."
            "Could not find the function" in message || "PGRST202" in message ->
                "Fonction introuvable : exécutez le script SQL admin sur Supabase."
            "404" in message && ADMIN_FUNCTION in message ->
                "Edge Function « admin-users » non déployée."
            "Unable to resolve host" in message || "timeout" in message.lowercase() ->
                "Pas de connexion Internet."
            else -> message.lineSequence().firstOrNull()?.take(160) ?: "Erreur inconnue"
        }
    }

    // ================= DIVERS =================

    private fun confirm(title: String, message: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Confirmer") { _, _ -> onYes() }
            .show()
    }

    private fun confirmLogout() {
        confirm("Se déconnecter ?", "Vous quitterez l'espace administrateur.") {
            lifecycleScope.launch {
                runCatching { SupabaseClient.client.auth.signOut() }
                startActivity(
                    Intent(this@AdminDashboardActivity, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                )
            }
        }
    }

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
