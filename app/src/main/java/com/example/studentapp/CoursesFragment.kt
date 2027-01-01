package com.example.studentapp

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.ui.UiKit
import com.google.android.material.progressindicator.LinearProgressIndicator
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class CourseSupport(
    val id: String,
    val title: String,
    val description: String? = null,
    @SerialName("file_path")
    val filePath: String,
    @SerialName("is_published")
    val isPublished: Boolean
)

class CoursesFragment : Fragment(R.layout.fragment_courses) {

    private data class CourseEntry(val rowView: View, val searchText: String)

    private val courseEntries = mutableListOf<CourseEntry>()
    private var downloading = false

    private var listContainer: LinearLayout? = null
    private var tvStatus: TextView? = null
    private var progress: LinearProgressIndicator? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        UiKit.header(view, title = "Mes Cours")

        listContainer = view.findViewById(R.id.coursesListContainer)
        tvStatus = view.findViewById(R.id.tvCoursesStatus)
        progress = view.findViewById(R.id.progressCourses)

        view.findViewById<EditText>(R.id.etSearchSubject).doAfterTextChanged {
            filterCourses(it?.toString().orEmpty())
        }

        loadSupports()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        listContainer = null
        tvStatus = null
        progress = null
        courseEntries.clear()
    }

    private fun loadSupports() {
        viewLifecycleOwner.lifecycleScope.launch {
            progress?.visibility = View.VISIBLE
            tvStatus?.text = "Chargement des supports..."
            try {
                val supports = SupabaseClient.client
                    .from("supports")
                    .select {
                        filter { eq("is_published", true) }
                    }
                    .decodeList<CourseSupport>()

                displaySupports(supports)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus?.text = "Impossible de charger les supports. Vérifiez votre connexion."
            } finally {
                progress?.visibility = View.GONE
            }
        }
    }

    private fun displaySupports(supports: List<CourseSupport>) {
        val container = listContainer ?: return
        container.removeAllViews()
        courseEntries.clear()

        if (supports.isEmpty()) {
            tvStatus?.text = "Aucun support disponible pour le moment."
            return
        }
        tvStatus?.text = "${supports.size} support(s) disponible(s)"

        supports.forEach { support ->
            val style = UiKit.subjectStyle(support.title)
            lateinit var row: View
            row = UiKit.row(
                parent = container,
                title = support.title,
                subtitle = support.description?.takeIf { it.isNotBlank() } ?: "Support de cours",
                meta = "PDF • Appuyez pour ouvrir",
                icon = style.icon,
                tone = style.tone,
                onClick = { downloadSupport(support, row) }
            )
            // Icône de téléchargement à la place du chevron
            row.findViewById<ImageView>(R.id.rowChevron).apply {
                setImageResource(R.drawable.ic_download)
                imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.royal_blue)
                )
            }
            container.addView(row)
            courseEntries.add(
                CourseEntry(row, UiKit.normalize("${support.title} ${support.description.orEmpty()}"))
            )
        }
    }

    private fun downloadSupport(support: CourseSupport, row: View) {
        if (downloading) return
        val meta = row.findViewById<TextView>(R.id.rowMeta)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                downloading = true
                meta.text = "Téléchargement..."

                val pdfBytes = withContext(Dispatchers.IO) {
                    SupabaseClient.client.storage
                        .from("course-supports")
                        .downloadAuthenticated(support.filePath)
                }

                val file = withContext(Dispatchers.IO) {
                    val directory = File(requireContext().cacheDir, "course_supports")
                    if (!directory.exists()) directory.mkdirs()
                    File(directory, "${support.id.replace("-", "")}.pdf").apply {
                        writeBytes(pdfBytes)
                    }
                }

                val uri: Uri = FileProvider.getUriForFile(
                    requireContext(),
                    "${requireContext().packageName}.fileprovider",
                    file
                )

                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Ouvrir le support PDF"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(
                    requireContext(),
                    "Erreur PDF : ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                downloading = false
                meta.text = "PDF • Appuyez pour ouvrir"
            }
        }
    }

    private fun filterCourses(queryText: String) {
        val query = UiKit.normalize(queryText.trim())
        var visible = 0
        courseEntries.forEach { entry ->
            val matches = query.isEmpty() || entry.searchText.contains(query)
            entry.rowView.visibility = if (matches) View.VISIBLE else View.GONE
            if (matches) visible++
        }
        if (courseEntries.isNotEmpty()) {
            tvStatus?.text = if (query.isEmpty()) {
                "${courseEntries.size} support(s) disponible(s)"
            } else {
                "$visible résultat(s) pour « ${queryText.trim()} »"
            }
        }
    }
}
