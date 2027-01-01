
package com.example.studentapp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface StudentDao {

    // ETUDIANTS

    @Query("SELECT COUNT(*) FROM students")
    suspend fun countStudents(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStudents(students: List<StudentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStudent(student: StudentEntity)

    @Query("SELECT * FROM students WHERE email = :email LIMIT 1")
    suspend fun getStudentByEmail(email: String): StudentEntity?

    @Query("SELECT * FROM students WHERE isSynced = 0")
    suspend fun getUnsyncedStudents(): List<StudentEntity>

    @Query("""
        UPDATE students
        SET supabaseId = :supabaseId,
            isSynced = 1
        WHERE email = :email
    """)
    suspend fun markStudentAsSynced(
        email: String,
        supabaseId: String
    )

    @Update
    suspend fun updateStudent(student: StudentEntity)

    // NOTES

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGrades(grades: List<GradeEntity>)

    @Query("""
        SELECT * FROM grades
        WHERE studentEmail = :email
        AND semester = :semester
        ORDER BY subject ASC
    """)
    suspend fun getGradesForSemester(
        email: String,
        semester: Int
    ): List<GradeEntity>

    // COURS

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourses(courses: List<CourseEntity>)

    @Query("SELECT * FROM courses ORDER BY title ASC")
    suspend fun getAllCourses(): List<CourseEntity>

    // EMPLOI DU TEMPS

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTimetableSlots(
        slots: List<TimetableEntity>
    )

    @Query("""
        SELECT * FROM timetable
        WHERE dayOfWeek = :day
        ORDER BY timeSlot ASC
    """)
    suspend fun getTimetableForDay(day: String): List<TimetableEntity>

    // ABSENCES

    @Query("DELETE FROM absences WHERE studentEmail = :email")
    suspend fun deleteAbsencesForStudent(email: String)

    @Transaction
    suspend fun replaceAbsences(email: String, absences: List<AbsenceEntity>) {
        deleteAbsencesForStudent(email)
        insertAbsences(absences)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAbsences(absences: List<AbsenceEntity>)

    @Query("""
        SELECT * FROM absences
        WHERE studentEmail = :email
        ORDER BY date DESC
    """)
    suspend fun getAbsencesForStudent(email: String): List<AbsenceEntity>
}
