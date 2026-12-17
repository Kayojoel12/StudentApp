
package com.example.studentapp.data

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.round

class StudentRepository(private val dao: StudentDao) {

    suspend fun authenticate(
        email: String,
        password: String
    ): StudentEntity? {
        val student = dao.getStudentByEmail(email.trim())
        return if (student != null && student.password == password.trim()) {
            student
        } else {
            null
        }
    }

    suspend fun getStudentByEmail(email: String): StudentEntity? {
        return dao.getStudentByEmail(email.trim())
    }

    suspend fun importStudentsFromCsvIfEmpty(inputStream: InputStream): Int {
        if (dao.countStudents() > 0) return 0
        return importStudentsFromCsv(inputStream)
    }

    suspend fun importStudentsFromCsv(inputStream: InputStream): Int {
        val reader = BufferedReader(InputStreamReader(inputStream))
        val studentsToInsert = mutableListOf<StudentEntity>()

        reader.useLines { lines ->
            lines.forEachIndexed { index, rawLine ->
                val cleanedLine = rawLine.trim()

                if (cleanedLine.isNotEmpty()) {
                    val isHeader = index == 0 &&
                            cleanedLine.lowercase().startsWith("fullname")

                    if (!isHeader) {
                        val parts = cleanedLine.split(",").map { it.trim() }

                        if (parts.size >= 3) {
                            val fullName = parts[0]
                            val email = parts[1]
                            val password = parts[2]
                            val degree = if (
                                parts.size >= 4 && parts[3].isNotEmpty()
                            ) {
                                parts[3]
                            } else {
                                "Licence Génie Logiciel"
                            }

                            if (
                                fullName.isNotEmpty() &&
                                email.isNotEmpty() &&
                                password.isNotEmpty()
                            ) {
                                studentsToInsert.add(
                                    StudentEntity(
                                        fullName = fullName,
                                        email = email,
                                        password = password,
                                        degree = degree
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        if (studentsToInsert.isNotEmpty()) {
            dao.insertStudents(studentsToInsert)
        }

        return studentsToInsert.size
    }

    suspend fun getOrSeedGrades(
        email: String,
        semester: Int
    ): List<GradeEntity> {
        val existing = dao.getGradesForSemester(email, semester)

        if (existing.isNotEmpty()) {
            return existing
        }

        val defaults = if (semester == 1) {
            listOf(
                GradeEntity(studentEmail = email, semester = 1, subject = "Mathématiques", score = 16.5),
                GradeEntity(studentEmail = email, semester = 1, subject = "Informatique", score = 17.0),
                GradeEntity(studentEmail = email, semester = 1, subject = "Physique-Chimie", score = 14.0),
                GradeEntity(studentEmail = email, semester = 1, subject = "Français", score = 15.5)
            )
        } else {
            listOf(
                GradeEntity(studentEmail = email, semester = 2, subject = "Algorithmique", score = 16.0),
                GradeEntity(studentEmail = email, semester = 2, subject = "Bases de données", score = 17.5),
                GradeEntity(studentEmail = email, semester = 2, subject = "Réseaux", score = 15.0),
                GradeEntity(studentEmail = email, semester = 2, subject = "Anglais", score = 14.5)
            )
        }

        dao.insertGrades(defaults)
        return dao.getGradesForSemester(email, semester)
    }

    suspend fun calculateSemesterAverage(
        email: String,
        semester: Int
    ): Double {
        val grades = dao.getGradesForSemester(email, semester)

        if (grades.isEmpty()) return 0.0

        val average = grades.map { it.score }.average()
        return round(average * 10.0) / 10.0
    }
}
