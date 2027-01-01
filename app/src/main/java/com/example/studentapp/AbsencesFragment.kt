package com.example.studentapp

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.AbsenceEntity
import com.example.studentapp.data.AbsenceSync
import com.example.studentapp.data.isLate
import com.example.studentapp.ui.StudentSession
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit
import kotlinx.coroutines.launch

class AbsencesFragment : Fragment(R.layout.fragment_absences) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(
            view,
            title = "Mes Absences",
            onBack = { (activity as? MainActivity)?.goBack() }
        )

        viewLifecycleOwner.lifecycleScope.launch {
            val info = StudentSession.load(requireActivity())
            val absences = AbsenceSync.load(requireContext().applicationContext, info.email)
            render(view, absences.items)
            if (!absences.upToDate) {
                Toast.makeText(
                    requireContext(),
                    "Hors connexion : dernières absences enregistrées sur ce téléphone.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun render(view: View, items: List<AbsenceEntity>) {
        val late = items.count { it.isLate }
        view.findViewById<TextView>(R.id.tvTotalAbsences).text = (items.size - late).toString()
        view.findViewById<TextView>(R.id.tvJustifiedCount).text =
            if (items.isEmpty()) "Aucune absence" else "${items.size - late} absence(s)"
        view.findViewById<TextView>(R.id.tvUnjustifiedCount).text =
            if (items.isEmpty()) "" else "$late retard(s)"

        val container = view.findViewById<LinearLayout>(R.id.absencesHistoryContainer)
        container.removeAllViews()

        items.forEach { item ->
            val status = if (item.isLate) "Retard" else "Absence"
            container.addView(
                UiKit.row(
                    parent = container,
                    title = item.date.split('-').reversed().joinToString("/"),
                    subtitle = item.courseTitle,
                    meta = status,
                    icon = if (item.isLate) R.drawable.ic_time else R.drawable.ic_error_circle,
                    tone = if (item.isLate) Tone.AMBER else Tone.RED,
                    chevron = false,
                    onClick = {
                        Toast.makeText(
                            requireContext(),
                            "${item.courseTitle} : $status",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ).also { row ->
                    row.findViewById<TextView>(R.id.rowMeta).apply {
                        setTextColor(
                            androidx.core.content.ContextCompat.getColor(
                                context,
                                if (item.isLate) R.color.amber_icon else R.color.red_icon
                            )
                        )
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    }
                }
            )
        }
    }
}
