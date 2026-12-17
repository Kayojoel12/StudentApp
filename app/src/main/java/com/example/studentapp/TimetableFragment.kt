package com.example.studentapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.studentapp.ui.ScheduleData
import com.example.studentapp.ui.UiKit
import com.google.android.material.card.MaterialCardView

class TimetableFragment : Fragment(R.layout.fragment_timetable) {

    private var selectedDay = ScheduleData.todayIndex()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(
            view,
            title = "Emploi du Temps",
            onBack = { (activity as? MainActivity)?.goBack() },
            actionIcon = R.drawable.ic_event,
            actionDescription = "Revenir à aujourd'hui",
            onAction = {
                selectedDay = ScheduleData.todayIndex()
                render(view)
            }
        )

        savedInstanceState?.getInt(KEY_DAY)?.let { selectedDay = it }
        render(view)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_DAY, selectedDay)
    }

    private fun render(view: View) {
        renderDays(view.findViewById(R.id.dayTabs), view)
        renderSlots(view)
    }

    private fun renderDays(container: LinearLayout, root: View) {
        val ctx = container.context
        val dates = ScheduleData.weekDates()
        val inflater = LayoutInflater.from(ctx)
        container.removeAllViews()

        ScheduleData.dayShort.forEachIndexed { index, name ->
            val day = index + 1
            val selected = day == selectedDay
            val card = inflater.inflate(R.layout.item_day, container, false) as MaterialCardView
            card.setCardBackgroundColor(
                ContextCompat.getColor(ctx, if (selected) R.color.royal_blue else R.color.white)
            )
            card.cardElevation = UiKit.dp(ctx, if (selected) 6 else 1).toFloat()
            card.findViewById<TextView>(R.id.dayName).apply {
                text = name
                setTextColor(ContextCompat.getColor(ctx, if (selected) R.color.white else R.color.text_secondary))
            }
            card.findViewById<TextView>(R.id.dayNumber).apply {
                text = dates[index].toString()
                setTextColor(ContextCompat.getColor(ctx, if (selected) R.color.white else R.color.text_primary))
            }
            card.contentDescription = "$name ${dates[index]}"
            card.setOnClickListener {
                selectedDay = day
                render(root)
            }
            container.addView(card)
        }
    }

    private fun renderSlots(view: View) {
        val container = view.findViewById<LinearLayout>(R.id.slotsContainer)
        container.removeAllViews()
        val slots = ScheduleData.week[selectedDay].orEmpty()

        view.findViewById<TextView>(R.id.tvDaySummary).text = when (slots.size) {
            0 -> "Aucun cours ce jour"
            1 -> "1 cours prévu"
            else -> "${slots.size} cours prévus"
        }

        slots.forEach { slot ->
            val style = UiKit.subjectStyle(slot.subject)
            container.addView(
                UiKit.row(
                    parent = container,
                    title = slot.subject,
                    subtitle = slot.timeRange,
                    meta = "${slot.room} • ${slot.teacher}",
                    icon = style.icon,
                    tone = style.tone,
                    accent = true,
                    chevron = false,
                    onClick = {
                        Toast.makeText(
                            requireContext(),
                            "${slot.subject} — ${slot.room}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            )
        }
    }

    private companion object {
        const val KEY_DAY = "selected_day"
    }
}
