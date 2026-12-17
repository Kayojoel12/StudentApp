package com.example.studentapp

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.teacher.TeacherBaseActivity
import com.example.studentapp.teacher.TeacherProfileRow
import com.example.studentapp.ui.UiKit
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class TeacherProfileUpdate(
    @SerialName("display_name") val displayName: String,
    val phone: String?,
    val specialty: String?,
    val department: String?,
    val bio: String?
)

/** Profil du professeur : informations + modification + déconnexion. */
class TeacherProfileActivity : TeacherBaseActivity() {

    override val navKey = "profile"
    private var profile: TeacherProfileRow? = null

    override fun onScreenCreated(savedInstanceState: Bundle?) {
        UiKit.header(findViewById(R.id.screenHeader), title = "Mon profil")
        reload()
    }

    override fun reload() {
        lifecycleScope.launch {
            setLoading(true)
            profile = runCatching {
                SupabaseClient.client.from("profiles").select { filter { eq("id", teacherId) } }
                    .decodeSingleOrNull<TeacherProfileRow>()
            }.getOrNull()
            setLoading(false)
            render()
        }
    }

    private fun render() {
        content.removeAllViews()
        val p = profile
        val email = p?.email ?: SupabaseClient.client.auth.currentUserOrNull()?.email ?: "—"
        val name = p?.displayName?.takeIf { it.isNotBlank() } ?: UiKit.nameFromEmail(email)

        // En-tête : avatar + nom + statut
        val headerBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }
        headerBlock.addView(TextView(this).apply {
            text = UiKit.initials(name)
            gravity = android.view.Gravity.CENTER
            textSize = 34f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.white))
            background = ContextCompat.getDrawable(context, R.drawable.bg_avatar)
            elevation = UiKit.dp(context, 4).toFloat()
        }, LinearLayout.LayoutParams(UiKit.dp(this, 104), UiKit.dp(this, 104)))
        headerBlock.addView(TextView(this).apply {
            text = name
            setTextAppearance(R.style.Text_ScreenTitle)
            textSize = 22f
            setPadding(0, UiKit.dp(context, 12), 0, 0)
        })
        headerBlock.addView(TextView(this).apply {
            val active = p?.isActive != false
            text = if (active) "● Professeur • compte actif" else "● Compte désactivé"
            setTextColor(ContextCompat.getColor(context, if (active) R.color.green_icon else R.color.red_icon))
            textSize = 14f
        })
        content.addView(headerBlock)

        // Carte d'informations
        val card = com.google.android.material.card.MaterialCardView(this, null, 0).apply {
            setCardBackgroundColor(ContextCompat.getColor(context, R.color.white))
            radius = UiKit.dp(context, 18).toFloat()
            cardElevation = UiKit.dp(context, 3).toFloat()
            strokeWidth = 0
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, UiKit.dp(context, 6), 0, UiKit.dp(context, 6))
        }
        listOf(
            Triple(R.drawable.ic_mail, "E-mail", email),
            Triple(R.drawable.ic_menu_book, "Spécialité", p?.specialty.orDash()),
            Triple(R.drawable.ic_school, "Département", p?.department.orDash()),
            Triple(R.drawable.ic_badge, "Téléphone", p?.phone.orDash())
        ).forEachIndexed { i, (icon, label, value) ->
            if (i > 0) list.addView(divider())
            list.addView(infoLine(list, icon, label, value))
        }
        card.addView(list)
        content.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@TeacherProfileActivity, 20) })

        p?.bio?.takeIf { it.isNotBlank() }?.let { bio ->
            addSection("À propos")
            content.addView(TextView(this).apply {
                text = bio
                setTextAppearance(R.style.Text_Body)
            })
        }

        // Boutons
        content.addView(MaterialButton(this).apply {
            text = "Modifier mon profil"
            setIconResource(R.drawable.ic_edit)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            cornerRadius = UiKit.dp(context, 28)
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.btn_primary_bg)
            setTextColor(ContextCompat.getColor(context, R.color.white))
            iconTint = ContextCompat.getColorStateList(context, R.color.white)
            minHeight = UiKit.dp(context, 54)
            setOnClickListener { showEditDialog() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@TeacherProfileActivity, 24) })

        content.addView(MaterialButton(this, null, android.R.attr.borderlessButtonStyle).apply {
            backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            text = "Se déconnecter"
            isAllCaps = false
            textSize = 15f
            setIconResource(R.drawable.ic_logout)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            setTextColor(ContextCompat.getColor(context, R.color.red_icon))
            iconTint = ContextCompat.getColorStateList(context, R.color.red_icon)
            setOnClickListener { confirmLogout() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@TeacherProfileActivity, 8) })
    }

    private fun String?.orDash() = this?.takeIf { it.isNotBlank() } ?: "Non renseigné"

    private fun infoLine(parent: LinearLayout, @DrawableRes icon: Int, label: String, value: String): View =
        LayoutInflater.from(this).inflate(R.layout.item_info_line, parent, false).apply {
            findViewById<ImageView>(R.id.infoIcon).setImageResource(icon)
            findViewById<TextView>(R.id.infoLabel).text = label
            findViewById<TextView>(R.id.infoValue).text = value
        }

    private fun divider() = View(this).apply {
        setBackgroundColor(ContextCompat.getColor(context, R.color.divider))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(context, 1)).apply {
            marginStart = UiKit.dp(context, 52)
            marginEnd = UiKit.dp(context, 18)
        }
    }

    private fun showEditDialog() {
        val p = profile
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(context, 24), UiKit.dp(context, 8), UiKit.dp(context, 24), 0)
        }
        fun field(hint: String, value: String?, multiline: Boolean = false): TextInputEditText {
            val til = TextInputLayout(this).apply { this.hint = hint }
            val et = TextInputEditText(til.context).apply {
                setText(value.orEmpty())
                inputType = if (multiline) android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
            }
            til.addView(et)
            form.addView(til, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiKit.dp(this@TeacherProfileActivity, 8) })
            return et
        }
        val etName = field("Nom complet *", p?.displayName)
        val etSpecialty = field("Spécialité", p?.specialty)
        val etDepartment = field("Département", p?.department)
        val etPhone = field("Téléphone", p?.phone).apply { inputType = android.text.InputType.TYPE_CLASS_PHONE }
        val etBio = field("Présentation", p?.bio, multiline = true)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Modifier mon profil")
            .setView(android.widget.ScrollView(this).apply { addView(form) })
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text?.toString()?.trim().orEmpty()
                if (name.length < 2) {
                    etName.error = "Nom obligatoire"
                    return@setOnClickListener
                }
                lifecycleScope.launch {
                    setLoading(true)
                    try {
                        SupabaseClient.client.from("profiles").update(
                            TeacherProfileUpdate(
                                displayName = name,
                                phone = etPhone.text?.toString()?.trim()?.ifBlank { null },
                                specialty = etSpecialty.text?.toString()?.trim()?.ifBlank { null },
                                department = etDepartment.text?.toString()?.trim()?.ifBlank { null },
                                bio = etBio.text?.toString()?.trim()?.ifBlank { null }
                            )
                        ) { filter { eq("id", teacherId) } }
                        toast("Profil mis à jour")
                        dialog.dismiss()
                        reload()
                    } catch (e: Exception) {
                        toast(friendlyError(e))
                    } finally {
                        setLoading(false)
                    }
                }
            }
        }
        dialog.show()
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Se déconnecter ?")
            .setMessage("Vous devrez vous reconnecter pour accéder à votre espace.")
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Déconnexion") { _, _ ->
                lifecycleScope.launch {
                    runCatching { SupabaseClient.client.auth.signOut() }
                    startActivity(Intent(this@TeacherProfileActivity, LoginActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                }
            }
            .show()
    }
}
