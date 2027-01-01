package com.example.studentapp

import android.os.Bundle
import android.text.InputType.TYPE_CLASS_TEXT
import android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
import android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.PasswordHasher
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.StudentEntity
import com.example.studentapp.ui.StudentInfo
import com.example.studentapp.ui.StudentSession
import com.example.studentapp.ui.UiKit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ProfileFragment : Fragment(R.layout.fragment_profile) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(
            view,
            title = "Mon Profil",
            actionIcon = R.drawable.ic_gear,
            actionDescription = "Changer le mot de passe",
            onAction = {
                showPasswordDialog()
            }
        )
        view.findViewById<View>(R.id.btnHeaderAction).let {
            (it as? com.google.android.material.button.MaterialButton)?.iconTint =
                ContextCompat.getColorStateList(requireContext(), R.color.text_primary)
        }

        view.findViewById<View>(R.id.btnEditProfile).setOnClickListener {
            showNameDialog(view)
        }

        view.findViewById<View>(R.id.tvLogoutProfile).setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Se déconnecter ?")
                .setMessage("Vous devrez vous reconnecter pour accéder à votre espace.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Déconnexion") { _, _ ->
                    Toast.makeText(requireContext(), "Déconnexion réussie", Toast.LENGTH_SHORT).show()
                    (activity as? MainActivity)?.logout()
                }
                .show()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            bind(view, StudentSession.load(requireActivity()))
        }
    }

    // ================= MODIFICATION =================

    private fun showNameDialog(root: View) {
        val (form, fields) = form("Nom complet" to (TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_CAP_WORDS))
        val etName = fields[0]
        etName.setText(root.findViewById<TextView>(R.id.tvNameProfile).text)

        showForm("Modifier mon profil", form) {
            val name = etName.text?.toString()?.trim().orEmpty().replace(Regex("\\s+"), " ")
            if (name.length < 2) {
                etName.error = "Au moins 2 caractères"
                return@showForm null
            }
            suspend {
                val user = requireUser()
                SupabaseClient.client.from("profiles")
                    .update(mapOf("display_name" to name)) { filter { eq("id", user) } }
                updateLocal { it.copy(fullName = name) }
                bind(root, StudentSession.load(requireActivity()))
                (activity as? MainActivity)?.refreshDrawerHeader()
                "Profil mis à jour"
            }
        }
    }

    private fun showPasswordDialog() {
        val type = TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_PASSWORD
        val (form, fields) = form("Nouveau mot de passe" to type, "Confirmer le mot de passe" to type)
        val (etPassword, etConfirm) = fields

        showForm("Changer le mot de passe", form) {
            val password = etPassword.text?.toString().orEmpty()
            // Mêmes règles qu'à l'inscription
            val error = when {
                password.length < 8 -> "Au moins 8 caractères"
                !password.any { it.isUpperCase() } -> "Ajoutez une majuscule"
                !password.any { it.isDigit() } -> "Ajoutez un chiffre"
                else -> null
            }
            if (error != null) {
                etPassword.error = error
                return@showForm null
            }
            if (etConfirm.text?.toString() != password) {
                etConfirm.error = "Les mots de passe ne correspondent pas"
                return@showForm null
            }
            suspend {
                requireUser()
                SupabaseClient.client.auth.updateUser { this.password = password }
                val hash = withContext(Dispatchers.Default) { PasswordHasher.hash(password) }
                updateLocal { it.copy(password = hash, passwordHashed = true) }
                "Mot de passe modifié"
            }
        }
    }

    private fun requireUser(): String = SupabaseClient.client.auth.currentUserOrNull()?.id
        ?: error("Connectez-vous avec Internet pour modifier votre compte.")

    private suspend fun updateLocal(change: (StudentEntity) -> StudentEntity) {
        val email = requireActivity().intent?.getStringExtra("USER_EMAIL").orEmpty()
        val dao = StudentDatabase.getInstance(requireContext()).studentDao()
        dao.getStudentByEmail(email)?.let { dao.updateStudent(change(it)) }
    }

    private fun form(vararg specs: Pair<String, Int>): Pair<View, List<TextInputEditText>> {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(ctx, 24), UiKit.dp(ctx, 8), UiKit.dp(ctx, 24), 0)
        }
        val fields = specs.map { (label, type) ->
            val til = TextInputLayout(ctx).apply { hint = label }
            TextInputEditText(til.context).also {
                it.inputType = type
                til.addView(it)
                box.addView(til)
            }
        }
        return box to fields
    }

    /** [prepare] valide la saisie : null si elle est incorrecte, sinon l'enregistrement à lancer. */
    private fun showForm(title: String, form: View, prepare: () -> (suspend () -> String)?) {
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(form)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer", null)
            .create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                val save = prepare() ?: return@setOnClickListener
                button.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val message = save()
                        dialog.dismiss()
                        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val message = when (e) {
                            is IllegalStateException, is RestException -> e.message?.lineSequence()?.firstOrNull()
                            else -> null
                        }
                        Toast.makeText(
                            requireContext(),
                            message ?: "Enregistrement impossible. Vérifiez votre connexion.",
                            Toast.LENGTH_LONG
                        ).show()
                        button.isEnabled = true
                    }
                }
            }
        }
        dialog.show()
    }

    private fun bind(view: View, info: StudentInfo) {
        view.findViewById<TextView>(R.id.tvAvatarProfile).text = info.initials
        view.findViewById<TextView>(R.id.tvNameProfile).text = info.fullName
        view.findViewById<TextView>(R.id.tvLevelProfile).text = "Étudiant en ${info.level}"
        view.findViewById<TextView>(R.id.tvEmailProfile).text = info.email

        val container = view.findViewById<LinearLayout>(R.id.profileInfoContainer)
        container.removeAllViews()
        val rows = listOf(
            Triple(R.drawable.ic_mail, "Email", info.email),
            Triple(R.drawable.ic_badge, "Matricule", info.matricule),
            Triple(R.drawable.ic_school, "Filière", info.degree),
            Triple(R.drawable.ic_layers, "Niveau", info.level)
        )
        rows.forEachIndexed { index, (icon, label, value) ->
            if (index > 0) container.addView(divider(container))
            container.addView(infoLine(container, icon, label, value))
        }
    }

    private fun infoLine(parent: LinearLayout, @DrawableRes icon: Int, label: String, value: String): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_info_line, parent, false).apply {
            findViewById<ImageView>(R.id.infoIcon).setImageResource(icon)
            findViewById<TextView>(R.id.infoLabel).text = label
            findViewById<TextView>(R.id.infoValue).text = value
        }

    private fun divider(parent: LinearLayout) = View(parent.context).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(context, 1)
        ).apply {
            marginStart = UiKit.dp(context, 52)
            marginEnd = UiKit.dp(context, 18)
        }
    }
}
