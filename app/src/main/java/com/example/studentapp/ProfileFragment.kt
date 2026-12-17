package com.example.studentapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.ui.StudentInfo
import com.example.studentapp.ui.StudentSession
import com.example.studentapp.ui.UiKit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class ProfileFragment : Fragment(R.layout.fragment_profile) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(
            view,
            title = "Mon Profil",
            actionIcon = R.drawable.ic_gear,
            actionDescription = "Paramètres",
            onAction = {
                Toast.makeText(requireContext(), "Paramètres bientôt disponibles", Toast.LENGTH_SHORT).show()
            }
        )
        view.findViewById<View>(R.id.btnHeaderAction).let {
            (it as? com.google.android.material.button.MaterialButton)?.iconTint =
                ContextCompat.getColorStateList(requireContext(), R.color.text_primary)
        }

        view.findViewById<View>(R.id.btnEditProfile).setOnClickListener {
            Toast.makeText(requireContext(), "Modification du profil bientôt disponible", Toast.LENGTH_SHORT).show()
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
