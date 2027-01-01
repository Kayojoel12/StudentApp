package com.example.studentapp

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.data.AbsenceSync
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.isLate
import com.example.studentapp.data.StudentRepository
import com.example.studentapp.ui.ScheduleData
import com.example.studentapp.ui.StudentSession
import com.example.studentapp.ui.Tone
import com.example.studentapp.ui.UiKit
import kotlinx.coroutines.launch
import java.util.Locale

class HomeFragment : Fragment(R.layout.fragment_home) {

    private val main get() = activity as? MainActivity

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.findViewById<View>(R.id.btnDrawerMenu).setOnClickListener { main?.openDrawer() }
        view.findViewById<View>(R.id.btnTopBell).setOnClickListener {
            main?.navigate(MainActivity.Destination.NOTIFICATIONS)
        }
        view.findViewById<View>(R.id.cardGpa).setOnClickListener {
            main?.navigate(MainActivity.Destination.GRADES)
        }
        view.findViewById<View>(R.id.cardAbsences).setOnClickListener {
            main?.navigate(MainActivity.Destination.ABSENCES)
        }
        listOf(R.id.cardNextCourse, R.id.cardNextCourseDetail, R.id.tvSeeAllNext).forEach { id ->
            view.findViewById<View>(id).setOnClickListener {
                main?.navigate(MainActivity.Destination.TIMETABLE)
            }
        }

        bindNextCourse(view)
        buildQuickAccess(view.findViewById(R.id.gridQuickAccess))
        loadStudentData(view)
    }

    private fun bindNextCourse(view: View) {
        val next = ScheduleData.nextCourse()
        view.findViewById<TextView>(R.id.tvHomeNextCount).text =
            ScheduleData.remainingToday().toString()

        if (next == null) {
            view.findViewById<TextView>(R.id.tvNextCourseTitle).text = "Aucun cours prévu"
            return
        }
        val (dayLabel, slot) = next
        view.findViewById<TextView>(R.id.tvNextCourseTitle).text = slot.subject
        view.findViewById<TextView>(R.id.tvNextCourseTime).text = "$dayLabel • ${slot.start}"
        view.findViewById<TextView>(R.id.tvNextCourseRoom).text = slot.room
        view.findViewById<ImageView>(R.id.imgNextCourse)
            .setImageResource(UiKit.subjectStyle(slot.subject).icon)
    }

    private fun buildQuickAccess(container: LinearLayout) {
        data class Quick(val label: String, @DrawableRes val icon: Int, val tone: Tone, val dest: MainActivity.Destination)

        val items = listOf(
            Quick("Emploi\ndu temps", R.drawable.ic_event, Tone.BLUE, MainActivity.Destination.TIMETABLE),
            Quick("Notes", R.drawable.ic_bar_chart, Tone.AMBER, MainActivity.Destination.GRADES),
            Quick("Absences", R.drawable.ic_check_circle, Tone.GREEN, MainActivity.Destination.ABSENCES),
            Quick("Tâches", R.drawable.ic_task, Tone.PURPLE, MainActivity.Destination.TASKS)
        )

        container.removeAllViews()
        val inflater = LayoutInflater.from(container.context)
        items.forEach { item ->
            val tile = inflater.inflate(R.layout.item_quick_access, container, false)
            UiKit.styleTile(tile.findViewById(R.id.quickTile), tile.findViewById(R.id.quickIcon), item.icon, item.tone)
            tile.findViewById<TextView>(R.id.quickLabel).text = item.label
            tile.contentDescription = item.label.replace('\n', ' ')
            tile.setOnClickListener { main?.navigate(item.dest) }
            container.addView(tile)
        }
        // Compense les marges latérales des tuiles pour aligner la grille sur le contenu
        (container.layoutParams as? LinearLayout.LayoutParams)?.let {
            val m = -UiKit.dp(container.context, 5)
            it.marginStart = m
            it.marginEnd = m
            container.layoutParams = it
        }
    }

    private fun loadStudentData(view: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            val info = StudentSession.load(requireActivity())
            view.findViewById<TextView>(R.id.tvWelcomeUser).text = "Bonjour, ${info.firstName} 👋"
            view.findViewById<TextView>(R.id.tvDegreeHome).text = "Étudiant en ${info.degree}"
            view.findViewById<TextView>(R.id.tvHomeAbsences).text =
                info.absencesCount.toString()
            viewLifecycleOwner.lifecycleScope.launch {
                val absences = AbsenceSync.load(requireContext().applicationContext, info.email)
                view.findViewById<TextView>(R.id.tvHomeAbsences).text =
                    absences.items.count { !it.isLate }.toString()
            }

            val average = runCatching {
                val repo = StudentRepository(StudentDatabase.getInstance(requireContext()).studentDao())
                val email = info.email
                repo.getOrSeedGrades(email, 1)
                repo.calculateSemesterAverage(email, 1)
            }.getOrDefault(0.0)

            view.findViewById<TextView>(R.id.tvHomeAverage).text = formatAverage(average)
        }
    }

    private fun formatAverage(value: Double): CharSequence {
        val main = String.format(Locale.FRANCE, "%.1f", value)
        return SpannableStringBuilder(main).apply {
            val start = length
            append(" / 20")
            setSpan(RelativeSizeSpan(0.6f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
