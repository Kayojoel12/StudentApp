package com.example.studentapp

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.studentapp.data.AbsenceEntity
import com.example.studentapp.data.PasswordHasher
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.isLate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalDataTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun replaceAbsences_neToucheQueLEtudiantConcerne() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, StudentDatabase::class.java).build()
        try {
            val dao = db.studentDao()
            fun absence(email: String, date: String, reason: String) =
                AbsenceEntity(studentEmail = email, courseTitle = "Maths", date = date, reason = reason)

            dao.replaceAbsences("b@test.fr", listOf(absence("b@test.fr", "2026-11-01", "absent")))
            dao.replaceAbsences("a@test.fr", listOf(absence("a@test.fr", "2026-10-01", "absent")))
            dao.replaceAbsences(
                "a@test.fr",
                listOf(absence("a@test.fr", "2026-12-01", "late"), absence("a@test.fr", "2026-12-15", "absent"))
            )

            val a = dao.getAbsencesForStudent("a@test.fr")
            assertEquals(listOf("2026-12-15", "2026-12-01"), a.map { it.date })
            assertEquals(listOf(false, true), a.map { it.isLate })
            assertEquals(1, dao.getAbsencesForStudent("b@test.fr").size)
        } finally {
            db.close()
        }
    }

    @Test
    fun taches_separeesParCompte_etAncienneListeRecuperee() {
        val prefs = context.getSharedPreferences("student_tasks", Context.MODE_PRIVATE)
        val before = prefs.all.toMap()
        try {
            prefs.edit().clear()
                .putString("tasks_json", """[{"id":"1","title":"Ancienne","due":"","status":"DONE"}]""")
                .commit()

            assertEquals(listOf("Ancienne"), TaskStore(context, "A@test.fr").load().map { it.title })
            assertFalse(TaskStore(context, "b@test.fr").load().any { it.title == "Ancienne" })
            assertEquals(listOf("Ancienne"), TaskStore(context, "a@test.fr").load().map { it.title })
        } finally {
            prefs.edit().clear().apply {
                before.forEach { (k, v) -> if (v is String) putString(k, v) }
            }.commit()
        }
    }

    @Test
    fun motDePasse_seulLeDernierEstAccepte() {
        val hash = PasswordHasher.hash("Nouveau2027")
        assertTrue(PasswordHasher.verify("Nouveau2027", hash))
        assertFalse(PasswordHasher.verify("Ancien2026", hash))
    }
}
