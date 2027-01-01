package com.example.studentapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.GradeEntity
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.StudentRepository
import com.example.studentapp.ui.StudentSession
import com.example.studentapp.ui.UiKit
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

class GradesFragment : Fragment(R.layout.fragment_grades) {

    private lateinit var repository: StudentRepository
    private var currentSemester = 1
    private var studentEmail = ""

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        repository = StudentRepository(StudentDatabase.getInstance(requireContext()).studentDao())
        currentSemester = savedInstanceState?.getInt(KEY_SEMESTER, 1) ?: 1

        UiKit.header(
            view,
            title = "Mes Notes",
            actionIcon = R.drawable.ic_bar_chart,
            actionDescription = "Changer de semestre",
            onAction = { showSemesterMenu(view.findViewById(R.id.btnSemester), view) }
        )

        val btnSemester = view.findViewById<MaterialButton>(R.id.btnSemester)
        btnSemester.setOnClickListener { showSemesterMenu(btnSemester, view) }

        viewLifecycleOwner.lifecycleScope.launch {
            studentEmail = StudentSession.load(requireActivity()).email
            loadSemester(view)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SEMESTER, currentSemester)
    }

    private fun showSemesterMenu(anchor: View, root: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, 1, 0, "Semestre 1")
            menu.add(0, 2, 1, "Semestre 2")
            setOnMenuItemClickListener { item ->
                currentSemester = item.itemId
                loadSemester(root)
                true
            }
        }.show()
    }

    private fun loadSemester(view: View) {
        view.findViewById<MaterialButton>(R.id.btnSemester).text = "Semestre $currentSemester"
        view.findViewById<TextView>(R.id.tvSemesterLabel).text = "Moyenne Semestre $currentSemester"

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val grades = repository.getOrSeedGrades(studentEmail, currentSemester)
                val average = repository.calculateSemesterAverage(studentEmail, currentSemester)
                val formatted = String.format(Locale.FRANCE, "%.1f", average)

                view.findViewById<TextView>(R.id.tvAverageScore).text = formatted
                view.findViewById<TextView>(R.id.tvSemesterAverage).text = "$formatted / 20"
                view.findViewById<CircularProgressIndicator>(R.id.circularProgressGrades)
                    .setProgressCompat((average * 10).toInt().coerceIn(0, 200), true)

                view.findViewById<TextView>(R.id.tvMention).apply {
                    text = UiKit.mention(average)
                    val icon = if (average >= 14) R.drawable.ic_celebration else 0
                    setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, icon, 0)
                    compoundDrawableTintList = ContextCompat.getColorStateList(
                        requireContext(), R.color.amber_icon
                    )
                }

                renderGradeRows(view.findViewById(R.id.gradesListContainer), grades)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    "Erreur de chargement : ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun renderGradeRows(container: LinearLayout, grades: List<GradeEntity>) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)

        grades.forEachIndexed { index, grade ->
            if (index > 0) {
                container.addView(View(container.context).apply {
                    setBackgroundColor(ContextCompat.getColor(context, R.color.divider))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, UiKit.dp(context, 1)
                    ).apply { marginStart = UiKit.dp(context, 64) }
                })
            }
            val line = inflater.inflate(R.layout.item_grade_line, container, false)
            val style = UiKit.subjectStyle(grade.subject)
            UiKit.styleTile(line.findViewById(R.id.gradeTile), line.findViewById(R.id.gradeIcon), style.icon, style.tone)
            line.findViewById<TextView>(R.id.gradeSubject).text = grade.subject
            line.findViewById<TextView>(R.id.gradeScore).apply {
                text = String.format(Locale.FRANCE, "%.1f", grade.score)
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (grade.score < 10) R.color.red_icon else R.color.text_primary
                    )
                )
            }
            container.addView(line)
        }
    }

    private companion object {
        const val KEY_SEMESTER = "semester"
    }
}
