package com.example.studentapp

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.ui.StudentSession
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit
import kotlinx.coroutines.launch

class AbsencesFragment : Fragment(R.layout.fragment_absences) {

    private data class AbsenceItem(
        val subject: String,
        val date: String,
        val justified: Boolean
    )

    /** Exemple affiché tant qu'aucune absence n'est enregistrée localement. */
    private val sampleAbsences = listOf(
        AbsenceItem("Mathématiques", "15/04/2025", justified = true),
        AbsenceItem("Physique", "02/03/2025", justified = false)
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(
            view,
            title = "Mes Absences",
            onBack = { (activity as? MainActivity)?.goBack() }
        )

        viewLifecycleOwner.lifecycleScope.launch {
            val info = StudentSession.load(requireActivity())
            val stored = runCatching {
                StudentDatabase.getInstance(requireContext()).studentDao()
                    .getAbsencesForStudent(info.email)
            }.getOrDefault(emptyList())

            val items = if (stored.isNotEmpty()) {
                stored.map { AbsenceItem(it.courseTitle, it.date, it.isJustified) }
            } else {
                sampleAbsences
            }
            render(view, items)
        }
    }

    private fun render(view: View, items: List<AbsenceItem>) {
        val justified = items.count { it.justified }
        view.findViewById<TextView>(R.id.tvTotalAbsences).text = items.size.toString()
        view.findViewById<TextView>(R.id.tvJustifiedCount).text = "$justified justifiée(s)"
        view.findViewById<TextView>(R.id.tvUnjustifiedCount).text =
            "${items.size - justified} non justifiée(s)"

        val container = view.findViewById<LinearLayout>(R.id.absencesHistoryContainer)
        container.removeAllViews()

        items.forEach { item ->
            val status = if (item.justified) "Justifiée" else "Non justifiée"
            container.addView(
                UiKit.row(
                    parent = container,
                    title = item.date,
                    subtitle = item.subject,
                    meta = status,
                    icon = if (item.justified) R.drawable.ic_check_circle else R.drawable.ic_error_circle,
                    tone = if (item.justified) Tone.GREEN else Tone.RED,
                    chevron = false,
                    onClick = {
                        Toast.makeText(
                            requireContext(),
                            "${item.subject} : $status",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                ).also { row ->
                    row.findViewById<TextView>(R.id.rowMeta).apply {
                        setTextColor(
                            androidx.core.content.ContextCompat.getColor(
                                context,
                                if (item.justified) R.color.green_icon else R.color.red_icon
                            )
                        )
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                    }
                }
            )
        }
    }
}
