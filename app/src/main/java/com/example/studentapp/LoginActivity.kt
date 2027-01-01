
package com.example.studentapp

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.PasswordHasher
import com.example.studentapp.data.StudentDao
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.StudentEntity
import com.example.studentapp.data.UserProfile
import com.example.studentapp.data.ProfileSync
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class LoginActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var tvSignUp: TextView
    private lateinit var tvTeacherAccess: TextView
    private lateinit var tvForgotPassword: TextView
    private lateinit var cbRememberMe: CheckBox
    private lateinit var progressBar: ProgressBar
    private lateinit var preferences: SharedPreferences

    private var navigationStarted = false

    // ================= UTILITAIRES =================

    private fun hasInternetConnection(): Boolean {
        val manager = getSystemService(
            Context.CONNECTIVITY_SERVICE
        ) as ConnectivityManager

        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network)
            ?: return false

        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    private fun setLoading(loading: Boolean) {
        btnLogin.isEnabled = !loading
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        etEmail.isEnabled = !loading
        etPassword.isEnabled = !loading
        tvSignUp.isEnabled = !loading
        tvTeacherAccess.isEnabled = !loading
        tvForgotPassword.isEnabled = !loading
    }

    private fun showToast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    // ================= VALIDATION =================

    private fun validateInputs(
        email: String,
        password: String
    ): String? {

        if (email.isEmpty() || password.isEmpty()) {
            return "Veuillez remplir tous les champs."
        }

        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            return "Adresse email invalide."
        }

        if (password.length < 6) {
            return "Mot de passe trop court."
        }

        return null
    }

    // ================= SE SOUVENIR DE MOI =================

    private fun saveRememberMe(
        remember: Boolean,
        email: String
    ) {
        preferences.edit().apply {
            if (remember) {
                putBoolean("remember_me", true)
                putString("remembered_email", email)
            } else {
                remove("remember_me")
                remove("remembered_email")
            }
        }.apply()
    }

    // ================= NAVIGATION SELON LE RÔLE =================

    private fun navigateByRole(
        role: String,
        email: String,
        userId: String
    ) {

        val destination = when (role) {
            "admin" -> AdminDashboardActivity::class.java
            "teacher" -> TeacherDashboardActivity::class.java
            "student" -> MainActivity::class.java
            else -> throw Exception("Rôle non reconnu : $role")
        }

        navigationStarted = true

        val intent = Intent(
            this,
            destination
        ).apply {
            putExtra("USER_EMAIL", email)
            putExtra("USER_ID", userId)
            putExtra("USER_ROLE", role)
        }

        startActivity(intent)
        finish()
    }

    // ================= MOT DE PASSE OUBLIÉ =================

    private fun handleForgotPassword() {

        val email = etEmail.text.toString()
            .trim()
            .lowercase()

        if (
            email.isEmpty() ||
            !Patterns.EMAIL_ADDRESS.matcher(email).matches()
        ) {
            showToast("Entrez d'abord votre adresse email ci-dessus.")
            etEmail.requestFocus()
            return
        }

        if (!hasInternetConnection()) {
            showToast(
                "Connexion Internet requise pour réinitialiser le mot de passe."
            )
            return
        }

        setLoading(true)

        lifecycleScope.launch {
            try {
                SupabaseClient.client.auth.resetPasswordForEmail(email)

                showToast(
                    "Un email de réinitialisation a été envoyé à $email."
                )

            } catch (e: RestException) {

                val message = when {
                    e.message?.contains("not found", true) == true ->
                        "Aucun compte n'est associé à cette adresse email."

                    e.message?.contains("rate limit", true) == true ->
                        "Trop de tentatives. Réessayez dans quelques minutes."

                    else -> "Erreur : ${e.message}"
                }

                showToast(message)

            } catch (e: Exception) {

                Log.e("FORGOT_PASSWORD", "Erreur", e)
                showToast(
                    "Impossible d'envoyer l'email de réinitialisation."
                )

            } finally {
                if (!isFinishing && !isDestroyed) {
                    setLoading(false)
                }
            }
        }
    }

    // ================= COMPTE CRÉÉ HORS LIGNE =================

    /**
     * Crée sur Supabase un compte inscrit sans connexion sur ce téléphone.
     * Renvoie false si ce n'est pas le cas (ou si le mot de passe est faux).
     */
    private suspend fun syncOfflineAccount(
        dao: StudentDao,
        email: String,
        password: String
    ): Boolean {
        val local = withContext(Dispatchers.IO) { dao.getStudentByEmail(email) }
        if (local == null || local.isSynced || !local.passwordHashed) return false

        val valid = withContext(Dispatchers.Default) {
            PasswordHasher.verify(password, local.password)
        }
        if (!valid) return false

        SupabaseClient.client.auth.signUpWith(Email) {
            this.email = email
            this.password = password
            data = buildJsonObject { put("full_name", local.fullName) }
        }
        withContext(Dispatchers.IO) {
            dao.updateStudent(
                local.copy(
                    isSynced = true,
                    supabaseId = SupabaseClient.client.auth.currentUserOrNull()?.id
                )
            )
        }
        return true
    }

    // ================= INITIALISATION =================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_login)

        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        tvSignUp = findViewById(R.id.tvSignUp)
        tvTeacherAccess = findViewById(R.id.tvTeacherAccess)
        tvForgotPassword = findViewById(R.id.tvForgotPassword)
        cbRememberMe = findViewById(R.id.cbRememberMe)
        progressBar = findViewById(R.id.progressBar)

        preferences = getSharedPreferences(
            "student_app_preferences",
            MODE_PRIVATE
        )

        cbRememberMe.isChecked =
            preferences.getBoolean("remember_me", false)

        if (cbRememberMe.isChecked) {
            etEmail.setText(
                preferences.getString("remembered_email", "")
            )
        }

        val dao = StudentDatabase.getInstance(this).studentDao()

        // « S'inscrire » mis en valeur en vert
        tvSignUp.text = androidx.core.text.HtmlCompat.fromHtml(
            "Pas encore de compte ? <b><font color='#079B78'>S'inscrire</font></b>",
            androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY
        )

        findViewById<android.view.View>(R.id.btnGoogleSignIn)?.setOnClickListener {
            showToast("Connexion Google bientôt disponible.")
        }

        // Inscription
        tvSignUp.setOnClickListener {
            startActivity(
                Intent(this, RegisterActivity::class.java)
            )
        }

        // Accès enseignant
        tvTeacherAccess.setOnClickListener {
            showToast(
                "Connectez-vous avec vos identifiants enseignant."
            )
        }

        // Mot de passe oublié
        tvForgotPassword.setOnClickListener {
            handleForgotPassword()
        }

        // ================= CONNEXION =================

        btnLogin.setOnClickListener {

            val email = etEmail.text.toString()
                .trim()
                .lowercase()

            val password = etPassword.text.toString()

            val error = validateInputs(email, password)

            if (error != null) {
                showToast(error)
                return@setOnClickListener
            }

            navigationStarted = false
            setLoading(true)

            lifecycleScope.launch {

                try {

                    val isOnline = hasInternetConnection()

                    // ================= MODE HORS LIGNE =================

                    if (!isOnline) {

                        val student = withContext(Dispatchers.IO) {
                            dao.getStudentByEmail(email)
                        }

                        if (student == null) {
                            throw Exception(
                                "Aucun compte trouvé sur cet appareil. Connectez-vous une première fois avec Internet."
                            )
                        }

                        val passwordValid =
                            if (student.passwordHashed) {
                                withContext(Dispatchers.Default) {
                                    PasswordHasher.verify(
                                        password,
                                        student.password
                                    )
                                }
                            } else {
                                student.password == password
                            }

                        if (!passwordValid) {
                            throw Exception("Mot de passe incorrect.")
                        }

                        saveRememberMe(
                            cbRememberMe.isChecked,
                            email
                        )

                        showToast(
                            "Bienvenue ${student.fullName} (mode hors ligne)"
                        )

                        navigationStarted = true

                        val intent = Intent(
                            this@LoginActivity,
                            MainActivity::class.java
                        ).apply {
                            putExtra("USER_EMAIL", email)
                            putExtra("USER_ROLE", "student")
                            student.supabaseId?.let {
                                putExtra("USER_ID", it)
                            }
                        }

                        startActivity(intent)
                        finish()

                        return@launch
                    }

                    // ================= MODE EN LIGNE =================

                    try {

                        try {
                            SupabaseClient.client.auth.signInWith(Email) {
                                this.email = email
                                this.password = password
                            }
                        } catch (e: RestException) {
                            // Compte créé hors ligne, pas encore sur le serveur
                            if (!syncOfflineAccount(dao, email, password)) throw e
                        }

                    } catch (e: RestException) {

                        val message = when {
                            e.message?.contains("invalid", true) == true ->
                                "Email ou mot de passe incorrect."

                            e.message?.contains(
                                "not confirmed",
                                true
                            ) == true ->
                                "Veuillez confirmer votre email avant de vous connecter."

                            e.message?.contains(
                                "email_not_confirmed",
                                true
                            ) == true ->
                                "Veuillez confirmer votre email avant de vous connecter."

                            else ->
                                "Erreur de connexion : ${e.message}"
                        }

                        throw Exception(message)
                    }

                    // ================= IDENTIFIANT SUPABASE =================

                    val userId = SupabaseClient.client
                        .auth
                        .currentUserOrNull()
                        ?.id
                        ?: throw Exception(
                            "Compte synchronisé. Confirmez votre e-mail puis connectez-vous."
                        )

                    // ================= RÉCUPÉRATION DU PROFIL =================

                    val profile = try {

                        SupabaseClient.client
                            .from("profiles")
                            .select {
                                filter {
                                    eq("id", userId)
                                }
                            }
                            .decodeSingleOrNull<UserProfile>()

                    } catch (e: Exception) {

                        Log.e(
                            "LOGIN_ERROR",
                            "Erreur décodage profil",
                            e
                        )

                        null
                    }

                    // Compte créé sans profil (déclencheur Supabase absent) :
                    // on crée le profil étudiant au lieu de bloquer la connexion.
                    val finalProfile = profile ?: ProfileSync.ensureStudentProfile(
                        userId,
                        SupabaseClient.client.auth.currentUserOrNull()
                            ?.userMetadata?.get("full_name")
                            ?.toString()?.trim('"')
                            ?: email.substringBefore("@")
                    )

                    if (finalProfile == null) {

                        SupabaseClient.client.auth.signOut()

                        throw Exception(
                            "Profil utilisateur introuvable pour $email. Contactez l'administrateur."
                        )
                    }

                    // ================= VÉRIFICATION DU COMPTE =================

                    if (!finalProfile.is_active) {

                        SupabaseClient.client.auth.signOut()

                        throw Exception(
                            "Votre compte est désactivé. Contactez l'administrateur."
                        )
                    }

                    // ================= NORMALISATION DU RÔLE =================

                    val role = finalProfile.role
                        ?.lowercase()
                        ?.trim()
                        ?: ""

                    val allowedRoles = listOf(
                        "teacher",
                        "admin",
                        "student"
                    )

                    if (role !in allowedRoles) {

                        SupabaseClient.client.auth.signOut()

                        throw Exception(
                            "Rôle utilisateur non autorisé : '${finalProfile.role}'"
                        )
                    }

                    // ================= CAS ADMIN =================

                    if (role == "admin") {

                        saveRememberMe(
                            cbRememberMe.isChecked,
                            email
                        )

                        showToast(
                            "Bienvenue administrateur $email"
                        )

                        navigateByRole(
                            "admin",
                            email,
                            userId
                        )

                        return@launch
                    }

                    // ================= CAS ENSEIGNANT =================

                    if (role == "teacher") {

                        saveRememberMe(
                            cbRememberMe.isChecked,
                            email
                        )

                        showToast(
                            "Bienvenue enseignant $email"
                        )

                        navigateByRole(
                            "teacher",
                            email,
                            userId
                        )

                        return@launch
                    }

                    // ================= CAS ÉTUDIANT =================

                    if (role == "student") {

                        // Nom réel du profil Supabase (sinon le début de l'e-mail)
                        val studentName = finalProfile.displayName?.trim()?.takeIf { it.isNotEmpty() }

                        withContext(Dispatchers.IO) {

                            val existing =
                                dao.getStudentByEmail(email)

                            // Toujours recalculé : le mot de passe a pu changer
                            // sur le serveur depuis la dernière connexion.
                            val hashedPassword = PasswordHasher.hash(password)

                            if (existing != null) {

                                dao.updateStudent(
                                    existing.copy(
                                        fullName = studentName ?: existing.fullName,
                                        password = hashedPassword,
                                        supabaseId = userId,
                                        isSynced = true,
                                        passwordHashed = true
                                    )
                                )

                            } else {

                                dao.insertStudent(
                                    StudentEntity(
                                        fullName = studentName
                                            ?: com.example.studentapp.ui.UiKit.nameFromEmail(email),
                                        email = email,
                                        password = hashedPassword,
                                        supabaseId = userId,
                                        isSynced = true,
                                        passwordHashed = true
                                    )
                                )
                            }
                        }

                        saveRememberMe(
                            cbRememberMe.isChecked,
                            email
                        )

                        showToast(
                            "Bienvenue étudiant $email"
                        )

                        navigateByRole(
                            "student",
                            email,
                            userId
                        )

                        return@launch
                    }

                } catch (e: Exception) {

                    Log.e(
                        "LOGIN_ERROR",
                        "Échec de connexion",
                        e
                    )

                    showToast(
                        e.message ?: "Erreur de connexion."
                    )

                } finally {

                    if (
                        !navigationStarted &&
                        !isFinishing &&
                        !isDestroyed
                    ) {
                        setLoading(false)
                    }
                }
            }
        }
    }
}
