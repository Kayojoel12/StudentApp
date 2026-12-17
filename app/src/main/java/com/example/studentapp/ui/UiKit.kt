package com.example.studentapp.ui

import android.content.Context
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.example.studentapp.R
import java.text.Normalizer
import java.util.Locale

/** Couple « fond doux / couleur vive » utilisé pour les pastilles d'icônes. */
enum class Tone(@ColorRes val soft: Int, @ColorRes val strong: Int) {
    GREEN(R.color.green_soft, R.color.green_icon),
    BLUE(R.color.blue_soft, R.color.blue_icon),
    AMBER(R.color.amber_soft, R.color.amber_icon),
    PURPLE(R.color.purple_soft, R.color.purple_icon),
    RED(R.color.red_soft, R.color.red_icon),
    TEAL(R.color.teal_soft, R.color.teal_icon)
}

data class SubjectStyle(@DrawableRes val icon: Int, val tone: Tone)

object UiKit {

    /** Associe une icône et une couleur à une matière d'après son nom. */
    fun subjectStyle(subject: String): SubjectStyle {
        val s = normalize(subject)
        return when {
            "web" in s || "dev" in s || "program" in s || "algo" in s ->
                SubjectStyle(R.drawable.ic_code, Tone.BLUE)
            "donnee" in s || "data" in s || "sql" in s ->
                SubjectStyle(R.drawable.ic_database, Tone.BLUE)
            "reseau" in s || "network" in s ->
                SubjectStyle(R.drawable.ic_network, Tone.PURPLE)
            "math" in s || "stat" in s ->
                SubjectStyle(R.drawable.ic_calculate, Tone.BLUE)
            "info" in s || "intelligence" in s || "logiciel" in s ->
                SubjectStyle(R.drawable.ic_monitor, Tone.AMBER)
            "chimie" in s && "physique" !in s ->
                SubjectStyle(R.drawable.ic_flask, Tone.RED)
            "physique" in s || "science" in s ->
                SubjectStyle(R.drawable.ic_flask, Tone.TEAL)
            "francais" in s || "anglais" in s || "langue" in s ->
                SubjectStyle(R.drawable.ic_translate, Tone.PURPLE)
            else -> SubjectStyle(R.drawable.ic_menu_book, Tone.GREEN)
        }
    }

    /** Applique fond doux + icône teintée sur une pastille. */
    fun styleTile(tile: View, icon: ImageView, @DrawableRes iconRes: Int, tone: Tone) {
        val ctx = tile.context
        tile.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, tone.soft))
        icon.setImageResource(iconRes)
        icon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, tone.strong))
    }

    /** Crée une ligne de liste (item_row) prête à être ajoutée dans un conteneur. */
    fun row(
        parent: ViewGroup,
        title: String,
        subtitle: String?,
        @DrawableRes icon: Int,
        tone: Tone,
        meta: String? = null,
        trailing: String? = null,
        @ColorRes trailingColor: Int = R.color.text_primary,
        accent: Boolean = false,
        chevron: Boolean = true,
        onClick: (() -> Unit)? = null
    ): View {
        val ctx = parent.context
        val view = LayoutInflater.from(ctx).inflate(R.layout.item_row, parent, false)

        styleTile(view.findViewById(R.id.rowIconTile), view.findViewById(R.id.rowIcon), icon, tone)

        view.findViewById<TextView>(R.id.rowTitle).text = title
        view.findViewById<TextView>(R.id.rowSubtitle).apply {
            text = subtitle
            visibility = if (subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        view.findViewById<TextView>(R.id.rowMeta).apply {
            text = meta
            visibility = if (meta.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        view.findViewById<TextView>(R.id.rowTrailing).apply {
            text = trailing
            setTextColor(ContextCompat.getColor(ctx, trailingColor))
            visibility = if (trailing.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        view.findViewById<View>(R.id.rowAccent).apply {
            visibility = if (accent) View.VISIBLE else View.GONE
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, tone.strong))
        }
        view.findViewById<View>(R.id.rowChevron).visibility =
            if (chevron) View.VISIBLE else View.GONE

        if (onClick != null) view.setOnClickListener { onClick() }
        return view
    }

    /** Configure l'en-tête commun (view_screen_header). */
    fun header(
        root: View,
        title: String,
        onBack: (() -> Unit)? = null,
        @DrawableRes actionIcon: Int? = null,
        actionDescription: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        root.findViewById<TextView>(R.id.tvHeaderTitle).text = title
        root.findViewById<View>(R.id.btnHeaderBack).apply {
            visibility = if (onBack != null) View.VISIBLE else View.GONE
            setOnClickListener { onBack?.invoke() }
        }
        root.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnHeaderAction).apply {
            if (actionIcon != null) {
                visibility = View.VISIBLE
                setIconResource(actionIcon)
                contentDescription = actionDescription
                setOnClickListener { onAction?.invoke() }
            } else {
                visibility = View.GONE
            }
        }
    }

    /** Mention selon la moyenne sur 20. */
    fun mention(average: Double): String = when {
        average >= 16 -> "Très bien !"
        average >= 14 -> "Bien !"
        average >= 12 -> "Assez bien"
        average >= 10 -> "Passable"
        average > 0 -> "À améliorer"
        else -> "Aucune note"
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.FRENCH), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /** « awa.diallo@ecole.fr » → « Awa Diallo » (si aucun nom n'est connu). */
    fun nameFromEmail(email: String?): String {
        val local = email?.substringBefore('@').orEmpty()
            .replace(Regex("[0-9]+"), "")
            .split('.', '_', '-')
            .filter { it.isNotBlank() }
        if (local.isEmpty()) return "Étudiant"
        return local.joinToString(" ") { part ->
            part.replaceFirstChar { it.titlecase(Locale.FRENCH) }
        }
    }

    fun initials(name: String): String =
        name.split(' ').filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "É" }
}
