package com.example.studentapp

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.example.studentapp.ui.UiKit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Statut d'une tâche, dans l'ordre des onglets. */
enum class TaskStatus(val label: String) { TODO("À faire"), IN_PROGRESS("En cours"), DONE("Terminées") }

data class StudentTask(
    val id: String,
    val title: String,
    val due: String,
    val status: TaskStatus
)

/** Stockage local des tâches (SharedPreferences, format JSON). */
class TaskStore(context: Context, email: String) {

    private val prefs = context.getSharedPreferences("student_tasks", Context.MODE_PRIVATE)
    private val key = "${LEGACY_KEY}_${email.trim().lowercase()}"

    init {
        // Ancienne version : une seule liste pour tout le téléphone.
        // Le premier compte ouvert la récupère.
        val legacy = prefs.getString(LEGACY_KEY, null)
        if (legacy != null) {
            prefs.edit().apply {
                if (!prefs.contains(key)) putString(key, legacy)
                remove(LEGACY_KEY)
            }.apply()
        }
    }

    fun load(): MutableList<StudentTask> {
        val raw = prefs.getString(key, null) ?: return defaults().also { save(it) }
        return runCatching {
            val array = JSONArray(raw)
            MutableList(array.length()) { i ->
                val o = array.getJSONObject(i)
                StudentTask(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    due = o.optString("due"),
                    status = TaskStatus.valueOf(o.getString("status"))
                )
            }
        }.getOrElse { defaults() }
    }

    fun save(tasks: List<StudentTask>) {
        val array = JSONArray()
        tasks.forEach { t ->
            array.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("due", t.due)
                    .put("status", t.status.name)
            )
        }
        prefs.edit().putString(key, array.toString()).apply()
    }

    private fun defaults() = mutableListOf(
        StudentTask(UUID.randomUUID().toString(), "Réviser Mathématiques", "Avant demain", TaskStatus.TODO),
        StudentTask(UUID.randomUUID().toString(), "Rendre le devoir d'info", "Avant vendredi", TaskStatus.TODO),
        StudentTask(UUID.randomUUID().toString(), "Préparer l'examen", "Avant lundi", TaskStatus.IN_PROGRESS)
    )

    private companion object {
        const val LEGACY_KEY = "tasks_json"
    }
}

class TasksFragment : Fragment(R.layout.fragment_tasks) {

    private lateinit var store: TaskStore
    private lateinit var tasks: MutableList<StudentTask>
    private var selectedStatus = TaskStatus.TODO

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        store = TaskStore(
            requireContext(),
            requireActivity().intent?.getStringExtra("USER_EMAIL").orEmpty()
        )
        tasks = store.load()

        UiKit.header(
            view,
            title = "Mes Tâches",
            onBack = { (activity as? MainActivity)?.goBack() }
        )

        val tabs = view.findViewById<TabLayout>(R.id.tabsTasks)
        TaskStatus.entries.forEach { tabs.addTab(tabs.newTab().setTag(it)) }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                selectedStatus = tab.tag as TaskStatus
                render(view)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })

        view.findViewById<View>(R.id.btnAddTask).setOnClickListener { showAddDialog(view) }
        render(view)
    }

    private fun render(root: View) {
        // Libellés des onglets avec compteur
        val tabs = root.findViewById<TabLayout>(R.id.tabsTasks)
        TaskStatus.entries.forEachIndexed { index, status ->
            val count = tasks.count { it.status == status }
            tabs.getTabAt(index)?.text = if (count > 0) "${status.label} $count" else status.label
        }

        val container = root.findViewById<LinearLayout>(R.id.tasksContainer)
        container.removeAllViews()
        val visible = tasks.filter { it.status == selectedStatus }
        root.findViewById<View>(R.id.tvTasksEmpty).visibility =
            if (visible.isEmpty()) View.VISIBLE else View.GONE

        val inflater = LayoutInflater.from(container.context)
        visible.forEach { task -> container.addView(taskView(inflater, container, task, root)) }
    }

    private fun taskView(inflater: LayoutInflater, parent: LinearLayout, task: StudentTask, root: View): View {
        val ctx = parent.context
        val view = inflater.inflate(R.layout.item_task, parent, false)
        val done = task.status == TaskStatus.DONE

        view.findViewById<TextView>(R.id.taskTitle).apply {
            text = task.title
            paintFlags = if (done) paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            else paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            alpha = if (done) 0.6f else 1f
        }
        view.findViewById<TextView>(R.id.taskDue).apply {
            text = task.due.ifBlank { "Sans échéance" }
            val size = UiKit.dp(ctx, 14)
            val clock = ContextCompat.getDrawable(ctx, R.drawable.ic_time)?.mutate()?.apply {
                setTint(ContextCompat.getColor(ctx, R.color.text_secondary))
                setBounds(0, 0, size, size)
            }
            setCompoundDrawablesRelative(clock, null, null, null)
        }
        view.findViewById<TextView>(R.id.taskStatus).apply {
            visibility = if (task.status == TaskStatus.IN_PROGRESS) View.VISIBLE else View.GONE
            text = "En cours"
        }
        view.findViewById<ImageButton>(R.id.taskCheck).apply {
            setImageResource(if (done) R.drawable.ic_check_circle else R.drawable.ic_circle_outline)
            imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(ctx, if (done) R.color.royal_blue else R.color.nav_unselected)
            )
            contentDescription = if (done) "Marquer à faire" else "Marquer comme terminée"
            setOnClickListener {
                updateStatus(task, if (done) TaskStatus.TODO else TaskStatus.DONE, root)
            }
        }

        // Appui : faire avancer la tâche (À faire → En cours → Terminée)
        view.setOnClickListener {
            val next = when (task.status) {
                TaskStatus.TODO -> TaskStatus.IN_PROGRESS
                TaskStatus.IN_PROGRESS -> TaskStatus.DONE
                TaskStatus.DONE -> TaskStatus.TODO
            }
            updateStatus(task, next, root)
        }
        // Appui long : supprimer
        view.setOnLongClickListener {
            MaterialAlertDialogBuilder(ctx)
                .setTitle("Supprimer la tâche ?")
                .setMessage("« ${task.title} » sera définitivement supprimée.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Supprimer") { _, _ ->
                    tasks.removeAll { it.id == task.id }
                    store.save(tasks)
                    render(root)
                }
                .show()
            true
        }
        return view
    }

    private fun updateStatus(task: StudentTask, status: TaskStatus, root: View) {
        val index = tasks.indexOfFirst { it.id == task.id }
        if (index < 0) return
        tasks[index] = task.copy(status = status)
        store.save(tasks)
        render(root)
    }

    private fun showAddDialog(root: View) {
        val content = layoutInflater.inflate(R.layout.dialog_add_task, null)
        val etTitle = content.findViewById<TextInputEditText>(R.id.etTaskTitle)
        val etDue = content.findViewById<TextInputEditText>(R.id.etTaskDue)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Nouvelle tâche")
            .setView(content)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ajouter", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = etTitle.text?.toString()?.trim().orEmpty()
                if (title.isEmpty()) {
                    etTitle.error = "Saisissez un intitulé"
                    return@setOnClickListener
                }
                tasks.add(
                    StudentTask(
                        id = UUID.randomUUID().toString(),
                        title = title,
                        due = etDue.text?.toString()?.trim().orEmpty(),
                        status = TaskStatus.TODO
                    )
                )
                store.save(tasks)
                root.findViewById<TabLayout>(R.id.tabsTasks).getTabAt(0)?.select()
                selectedStatus = TaskStatus.TODO
                render(root)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
