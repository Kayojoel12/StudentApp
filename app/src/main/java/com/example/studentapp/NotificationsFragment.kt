package com.example.studentapp

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.fragment.app.Fragment
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit

class NotificationsFragment : Fragment(R.layout.fragment_notifications) {

    private data class NotificationItem(
        val title: String,
        val date: String,
        @DrawableRes val icon: Int,
        val tone: Tone,
        val destination: MainActivity.Destination?
    )

    private val notifications = listOf(
        NotificationItem("Changement d'emploi du temps", "Aujourd'hui à 09:00", R.drawable.ic_event, Tone.BLUE, MainActivity.Destination.TIMETABLE),
        NotificationItem("Publication des notes du semestre", "Hier à 17:30", R.drawable.ic_bar_chart, Tone.AMBER, MainActivity.Destination.GRADES),
        NotificationItem("Nouveau support de cours disponible", "Il y a 2 jours", R.drawable.ic_menu_book, Tone.TEAL, MainActivity.Destination.COURSES),
        NotificationItem("Rappel : examen de Mathématiques", "Lundi à 08:00", R.drawable.ic_error_circle, Tone.RED, MainActivity.Destination.TASKS),
        NotificationItem("Absence enregistrée en Physique", "02/03/2025", R.drawable.ic_check_circle, Tone.GREEN, MainActivity.Destination.ABSENCES)
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(
            view,
            title = "Notifications",
            actionIcon = R.drawable.ic_check_circle,
            actionDescription = "Tout marquer comme lu",
            onAction = {
                Toast.makeText(requireContext(), "Toutes les notifications sont lues", Toast.LENGTH_SHORT).show()
            }
        )

        val container = view.findViewById<LinearLayout>(R.id.notificationsListContainer)
        notifications.forEach { item ->
            container.addView(
                UiKit.row(
                    parent = container,
                    title = item.title,
                    subtitle = item.date,
                    icon = item.icon,
                    tone = item.tone,
                    onClick = { item.destination?.let { (activity as? MainActivity)?.navigate(it) } }
                )
            )
        }
    }
}
