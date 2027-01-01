
package com.example.studentapp

import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class TeacherSubject(
    val id: String,
    val name: String
)

@Serializable
data class SupportInsert(
    val title: String,
    val description: String,
    @SerialName("file_path")
    val filePath: String,
    @SerialName("subject_id")
    val subjectId: String,
    @SerialName("teacher_id")
    val teacherId: String,
    @SerialName("is_published")
    val isPublished: Boolean
)

class AddSupportActivity : AppCompatActivity() {

    private var selectedPdfUri: Uri? = null
    private var selectedSubject: TeacherSubject? = null
    private var isPublishing = false

    private lateinit var etSupportTitle: TextInputEditText
    private lateinit var spinnerSubject: MaterialAutoCompleteTextView
    private lateinit var spinnerSemester: MaterialAutoCompleteTextView
    private lateinit var tvSelectedPdf: TextView
    private lateinit var btnPublishSupport: MaterialButton

    private val subjects = mutableListOf<TeacherSubject>()

    private val pdfPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->

            if (uri != null) {
                selectedPdfUri = uri

                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }

                tvSelectedPdf.text =
                    uri.lastPathSegment ?: "PDF sélectionné"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_support)

        etSupportTitle = findViewById(R.id.etSupportTitle)
        spinnerSubject = findViewById(R.id.spinnerSubject)
        spinnerSemester = findViewById(R.id.spinnerSemester)
        tvSelectedPdf = findViewById(R.id.tvSelectedPdf)

        com.example.studentapp.ui.UiKit.header(
            findViewById(R.id.screenHeader),
            title = "Ajouter un support",
            onBack = { finish() }
        )

        val btnChoosePdf =
            findViewById<MaterialButton>(R.id.btnChoosePdf)

        btnPublishSupport =
            findViewById(R.id.btnPublishSupport)

        val semesterAdapter = ArrayAdapter.createFromResource(
            this,
            R.array.semesters,
            android.R.layout.simple_dropdown_item_1line
        )

        spinnerSemester.setAdapter(semesterAdapter)

        spinnerSubject.setOnClickListener {
            spinnerSubject.showDropDown()
        }

        spinnerSemester.setOnClickListener {
            spinnerSemester.showDropDown()
        }

        btnChoosePdf.setOnClickListener {
            pdfPicker.launch(arrayOf("application/pdf"))
        }

        btnPublishSupport.setOnClickListener {
            publishSupport()
        }

        loadSubjects()
    }

    private fun loadSubjects() {
        lifecycleScope.launch {
            try {
                val teacherId =
                    SupabaseClient.client.auth.currentUserOrNull()?.id
                        ?: throw Exception("Aucun professeur connecté.")

                val result = SupabaseClient.client
                    .from("subjects")
                    .select {
                        filter {
                            eq("teacher_id", teacherId)
                        }
                    }
                    .decodeList<TeacherSubject>()

                subjects.clear()
                subjects.addAll(result)

                val adapter = ArrayAdapter(
                    this@AddSupportActivity,
                    android.R.layout.simple_dropdown_item_1line,
                    subjects.map { it.name }
                )

                spinnerSubject.setAdapter(adapter)

                spinnerSubject.setOnItemClickListener { _, _, position, _ ->
                    selectedSubject = subjects[position]
                }

                // Matière présélectionnée (depuis « Mes matières » ou « Mes supports »)
                intent.getStringExtra("SUBJECT_ID")?.let { wanted ->
                    subjects.firstOrNull { it.id == wanted }?.let {
                        selectedSubject = it
                        spinnerSubject.setText(it.name, false)
                    }
                }
                if (subjects.size == 1 && selectedSubject == null) {
                    selectedSubject = subjects.first()
                    spinnerSubject.setText(subjects.first().name, false)
                }

                if (subjects.isEmpty()) {
                    Toast.makeText(
                        this@AddSupportActivity,
                        "Aucune matière attribuée à votre compte.",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: Exception) {
                Toast.makeText(
                    this@AddSupportActivity,
                    "Erreur de chargement : ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun publishSupport() {

        if (isPublishing) return

        val title = etSupportTitle.text.toString().trim()
        val subject = selectedSubject
        val pdfUri = selectedPdfUri

        if (title.isEmpty()) {
            etSupportTitle.error = "Saisissez le titre"
            return
        }

        if (subject == null) {
            Toast.makeText(
                this,
                "Sélectionnez une matière.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (spinnerSemester.text.isNullOrBlank()) {
            Toast.makeText(
                this,
                "Sélectionnez un semestre.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (pdfUri == null) {
            Toast.makeText(
                this,
                "Sélectionnez un fichier PDF.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        lifecycleScope.launch {

            isPublishing = true
            btnPublishSupport.isEnabled = false
            btnPublishSupport.text = "Publication en cours..."

            try {
                val teacherId =
                    SupabaseClient.client.auth.currentUserOrNull()?.id
                        ?: throw Exception("Session professeur expirée.")

                val pdfBytes = withContext(Dispatchers.IO) {
                    contentResolver
                        .openInputStream(pdfUri)
                        ?.use { it.readBytes() }
                } ?: throw Exception("Impossible de lire le PDF.")

                if (pdfBytes.isEmpty()) {
                    throw Exception("Le fichier PDF est vide.")
                }

                if (pdfBytes.size > 20 * 1024 * 1024) {
                    throw Exception("Le PDF dépasse la limite de 20 Mo.")
                }

                val filePath =
                    "$teacherId/${UUID.randomUUID()}.pdf"

                // Envoi du PDF dans le bucket privé
                SupabaseClient.client.storage
                    .from("course-supports")
                    .upload(filePath, pdfBytes)

                // Enregistrement dans la table supports
                try {
                    SupabaseClient.client
                    .from("supports")
                    .insert(
                        SupportInsert(
                            title = title,
                            description = findViewById<android.widget.EditText>(R.id.etSupportDescription)
                                .text?.toString()?.trim()?.ifBlank { null } ?: title,
                            filePath = filePath,
                            subjectId = subject.id,
                            teacherId = teacherId,
                            isPublished = true
                        )
                    )
                } catch (e: Exception) {
                    // Sans ligne dans la table, le PDF envoyé serait inaccessible
                    withContext(NonCancellable) {
                        runCatching {
                            SupabaseClient.client.storage
                                .from("course-supports")
                                .delete(filePath)
                        }
                    }
                    throw e
                }

                Toast.makeText(
                    this@AddSupportActivity,
                    "Support publié avec succès !",
                    Toast.LENGTH_LONG
                ).show()

                finish()

            } catch (e: Exception) {

                Toast.makeText(
                    this@AddSupportActivity,
                    "Échec de publication : ${e.message}",
                    Toast.LENGTH_LONG
                ).show()

            } finally {
                isPublishing = false
                btnPublishSupport.isEnabled = true
                btnPublishSupport.text = "Publier le support"
            }
        }
    }
}
