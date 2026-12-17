package com.example.studentapp

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * Barre de navigation de l'espace professeur (même style que la barre étudiante).
 * Onglets : Accueil · Matières · Supports · Appel · Profil.
 */
object TeacherBottomNavigation {

    private const val FOOTER_HEIGHT = 72

    private data class Tab(val iconRes: Int, val label: String, val destination: String, val target: Class<*>)

    private val tabs = listOf(
        Tab(R.drawable.ic_home_ui, "Accueil", "home", TeacherDashboardActivity::class.java),
        Tab(R.drawable.ic_menu_book, "Matières", "subjects", TeacherSubjectsActivity::class.java),
        Tab(R.drawable.ic_download, "Supports", "courses", TeacherCoursesActivity::class.java),
        Tab(R.drawable.ic_check_circle, "Appel", "attendance", TeacherAttendanceActivity::class.java),
        Tab(R.drawable.ic_person, "Profil", "profile", TeacherProfileActivity::class.java)
    )

    fun create(context: Context, currentScreen: String, userId: String): View {
        val activeColor = ContextCompat.getColor(context, R.color.nav_selected)
        val inactiveColor = ContextCompat.getColor(context, R.color.nav_unselected)
        val indicatorColor = ContextCompat.getColor(context, R.color.royal_blue_soft)

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(context, R.color.white))
            elevation = dp(context, 10).toFloat()
            setPadding(dp(context, 4), 0, dp(context, 4), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(context, FOOTER_HEIGHT)
            )
        }

        val ripple = TypedValue().also {
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }

        tabs.forEach { tab ->
            val selected = currentScreen == tab.destination
            val color = if (selected) activeColor else inactiveColor

            val tabView = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                isFocusable = true
                contentDescription = tab.label
                if (ripple.resourceId != 0) foreground = ContextCompat.getDrawable(context, ripple.resourceId)
            }

            val icon = ImageView(context).apply {
                setImageResource(tab.iconRes)
                imageTintList = ColorStateList.valueOf(color)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
                if (selected) {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(context, 16).toFloat()
                        setColor(indicatorColor)
                    }
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }

            val title = TextView(context).apply {
                text = tab.label
                textSize = if (selected) 11.5f else 11f
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(color)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setPadding(0, dp(context, 4), 0, 0)
            }

            tabView.addView(icon, LinearLayout.LayoutParams(dp(context, 56), dp(context, 32)))
            tabView.addView(title)

            tabView.setOnClickListener {
                if (selected) return@setOnClickListener
                context.startActivity(Intent(context, tab.target).apply {
                    putExtra("USER_ID", userId)
                    addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                })
            }
            footer.addView(tabView)
        }
        return footer
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
