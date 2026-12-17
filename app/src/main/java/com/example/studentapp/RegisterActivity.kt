package com.example.studentapp

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.util.Log
import android.util.Patterns
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.PasswordHasher
import com.example.studentapp.data.ProfileSync
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.StudentEntity
import com.google.android.material.textfield.TextInputLayout
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

class RegisterActivity : AppCompatActivity() {

    private lateinit var etName: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirmPassword: EditText
    private lateinit var tilName: TextInputLayout
    private lateinit var tilEmail: TextInputLayout
    private lateinit var tilPassword: TextInputLayout
    private lateinit var tilConfirm: TextInputLayout
    private lateinit var btnRegister: Button
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        etName = findViewById(R.id.etName)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        etConfirmPassword = findViewById(R.id.etConfirmPassword)
        tilName = findViewById(R.id.tilName)
        tilEmail = findViewById(R.id.tilEmail)
        tilPassword = findViewById(R.id.tilPassword)
        tilConfirm = findViewById(R.id.tilConfirmPassword)
        btnRegister = findViewById(R.id.btnRegister)
        progressBar = findViewById(R.id.progressBar)

        findViewById<View>(R.id.btnBackRegister).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvGoToLogin).apply {
            text = HtmlCompat.fromHtml(
                "Déjà un compte ? <b><font color='#079B78'>Se connecter</font></b>",
                HtmlCompat.FROM_HTML_MODE_LEGACY
            )
            setOnClickListener { finish() }
        }

        // Effacer les erreurs dès que l'utilisateur corrige
        listOf(etName to tilName, etEmail to tilEmail, etConfirmPassword to tilConfirm)
            .forEach { (field, layout) -> field.doAfterTextChanged { layout.error = null; hideError() } }
        etPassword.doAfterTextChanged {
            tilPassword.error = null
            hideError()
            updatePasswordRules(it?.toString().orEmpty())
        }
        updatePasswordRules("")

        etConfirmPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                btnRegister.performClick(); true
            } else false
        }

        btnRegister.setOnClickListener { register() }
    }

    // ================= VALIDATION =================

    private fun updatePasswordRules(password: String) {
        fun TextView.mark(ok: Boolean) {
            val icon = if (ok) R.drawable.ic_check_circle else R.drawable.ic_circle_outline
            val color = ContextCompat.getColor(context, if (ok) R.color.green_icon else R.color.nav_unselected)
            val d = ContextCompat.getDrawable(context, icon)?.mutate()?.apply {
                setTint(color)
                val size = (16 * resources.displayMetrics.density).toInt()
                setBounds(0, 0, size, size)
            }
            setCompoundDrawablesRelative(d, null, null, null)
            setTextColor(ContextCompat.getColor(context, if (ok) R.color.text_primary else R.color.text_secondary))
        }
        findViewById<TextView>(R.id.ruleLength).mark(password.length >= 8)
        findViewById<TextView>(R.id.ruleUpper).mark(password.any { it.isUpperCase() })
        findViewById<TextView>(R.id.ruleDigit).mark(password.any { it.isDigit() })
    }

    /** Affiche les erreurs sous chaque champ ; renvoie true si tout est valide. */
    private fun validate(name: String, email: String, password: String, confirm: String): Boolean {
        tilName.error = when {
            name.isBlank() -> "Saisissez votre nom"
            name.length < 2 -> "Au moins 2 caractères"
            else -> null
        }
        tilEmail.error = when {
            email.isBlank() -> "Saisissez votre e-mail"
            !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Adresse e-mail invalide"
            else -> null
        }
        tilPassword.error = when {
            password.length < 8 -> "Au moins 8 caractères"
            !password.any { it.isUpperCase() } -> "Ajoutez une majuscule"
            !password.any { it.isDigit() } -> "Ajoutez un chiffre"
            else -> null
        }
        tilConfirm.error = when {
            confirm.isEmpty() -> "Confirmez le mot de passe"
            confirm != password -> "Les mots de passe ne correspondent pas"
            else -> null
        }
        val firstError = listOf(tilName, tilEmail, tilPassword, tilConfirm).firstOrNull { it.error != null }
        firstError?.editText?.requestFocus()
        return firstError == null
    }

    // ================= INSCRIPTION =================

    private fun register() {
        val name = etName.text.toString().trim().replace(Regex("\\s+"), " ")
        val email = etEmail.text.toString().trim().lowercase()
        val password = etPassword.text.toString()
        val confirm = etConfirmPassword.text.toString()

        hideError()
        if (!validate(name, email, password, confirm)) return

        setLoading(true)
        val dao = StudentDatabase.getInstance(this).studentDao()

        lifecycleScope.launch {
            try {
                val existing = withContext(Dispatchers.IO) { dao.getStudentByEmail(email) }
                if (existing != null && existing.isSynced) {
                    tilEmail.error = "Déjà inscrit"
                    showError("Un compte existe déjà avec cette adresse. Connectez-vous.")
                    return@launch
                }

                val passwordHash = withContext(Dispatchers.Default) { PasswordHasher.hash(password) }

                var supabaseId: String? = null
                var synced = false

                if (hasInternetConnection()) {
                    try {
                        SupabaseClient.client.auth.signUpWith(Email) {
                            this.email = email
                            this.password = password
                            data = buildJsonObject { put("full_name", name) }
                        }
                        synced = true
                        supabaseId = SupabaseClient.client.auth.currentUserOrNull()?.id

                        // Garantit la ligne « profiles » (sinon la connexion échoue)
                        supabaseId?.let { ProfileSync.ensureStudentProfile(it, name) }
                    } catch (e: RestException) {
                        Log.e("REGISTER", "Refus Supabase", e)
                        showError(signUpErrorMessage(e))
                        if (isAlreadyRegistered(e)) tilEmail.error = "Déjà inscrit"
                        return@launch
                    } catch (e: Exception) {
                        if (e !is HttpRequestException && e !is IOException) throw e
                        Log.w("REGISTER", "Réponse du serveur perdue, vérification…", e)

                        // La réponse peut se perdre alors que le compte a bien été
                        // créé : on tente une connexion avec les mêmes identifiants.
                        supabaseId = runCatching {
                            SupabaseClient.client.auth.signInWith(Email) {
                                this.email = email
                                this.password = password
                            }
                            SupabaseClient.client.auth.currentUserOrNull()?.id
                        }.getOrNull()

                        if (supabaseId != null) {
                            synced = true
                            ProfileSync.ensureStudentProfile(supabaseId!!, name)
                        } else {
                            Log.w("REGISTER", "Serveur injoignable, inscription locale")
                        }
                    }
                }

                // Enregistrement local (mode hors ligne + accès rapide)
                withContext(Dispatchers.IO) {
                    val entity = StudentEntity(
                        fullName = name,
                        email = email,
                        password = passwordHash,
                        supabaseId = supabaseId,
                        isSynced = synced,
                        passwordHashed = true
                    )
                    if (existing != null) {
                        dao.updateStudent(entity.copy(id = existing.id))
                    } else {
                        dao.insertStudent(entity)
                    }
                }

                if (synced && supabaseId != null) {
                    // Compte créé et connecté : directement vers l'espace étudiant
                    Toast.makeText(this@RegisterActivity, "Bienvenue $name !", Toast.LENGTH_LONG).show()
                    startActivity(
                        Intent(this@RegisterActivity, MainActivity::class.java).apply {
                            putExtra("USER_EMAIL", email)
                            putExtra("USER_ID", supabaseId)
                            putExtra("USER_ROLE", "student")
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                    )
                    finish()
                } else {
                    val message = if (synced) {
                        "Compte créé ! Confirmez votre e-mail puis connectez-vous."
                    } else {
                        "Pas de connexion : compte créé sur ce téléphone. Il sera synchronisé plus tard."
                    }
                    Toast.makeText(this@RegisterActivity, message, Toast.LENGTH_LONG).show()
                    setResult(RESULT_OK)
                    finish()
                }
            } catch (e: Exception) {
                Log.e("REGISTER", "Erreur pendant l'inscription", e)
                showError(e.message ?: "Erreur lors de l'inscription. Réessayez.")
            } finally {
                if (!isFinishing) setLoading(false)
            }
        }
    }

    private fun isAlreadyRegistered(e: RestException): Boolean {
        val text = "${e.error} ${e.message}".lowercase()
        return "already" in text || "user_already_exists" in text || "email_exists" in text
    }

    private fun signUpErrorMessage(e: RestException): String {
        val text = "${e.error} ${e.message}".lowercase()
        return when {
            isAlreadyRegistered(e) ->
                "Cette adresse e-mail est déjà inscrite. Connectez-vous ou utilisez « Mot de passe oublié »."
            "database error" in text ->
                "Le serveur n'a pas pu créer votre profil. L'administrateur doit exécuter le script SQL Supabase (déclencheur de profil)."
            "rate limit" in text || "over_email_send_rate_limit" in text || "429" in text ->
                "Trop de tentatives. Patientez quelques minutes puis réessayez."
            "weak" in text || "password should" in text ->
                "Mot de passe jugé trop faible par le serveur. Choisissez-en un plus long."
            "signup" in text && ("disabled" in text || "not allowed" in text) ->
                "Les inscriptions sont fermées. Contactez l'administration."
            "invalid" in text && "email" in text ->
                "Adresse e-mail refusée par le serveur."
            else -> "Inscription impossible : ${e.message?.lineSequence()?.firstOrNull() ?: "erreur serveur"}"
        }
    }

    // ================= UTILITAIRES =================

    private fun showError(message: String) {
        findViewById<TextView>(R.id.tvRegisterError).text = message
        findViewById<View>(R.id.cardRegisterError).visibility = View.VISIBLE
    }

    private fun hideError() {
        findViewById<View>(R.id.cardRegisterError).visibility = View.GONE
    }

    private fun setLoading(loading: Boolean) {
        btnRegister.isEnabled = !loading
        btnRegister.text = if (loading) "Création du compte..." else "Créer mon compte"
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        listOf(etName, etEmail, etPassword, etConfirmPassword).forEach { it.isEnabled = !loading }
    }

    private fun hasInternetConnection(): Boolean = try {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (e: Exception) {
        false
    }
}
