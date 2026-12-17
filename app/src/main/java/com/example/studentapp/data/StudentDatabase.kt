
package com.example.studentapp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        StudentEntity::class,
        GradeEntity::class,
        CourseEntity::class,
        TimetableEntity::class,
        AbsenceEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class StudentDatabase : RoomDatabase() {

    abstract fun studentDao(): StudentDao

    companion object {

        @Volatile
        private var INSTANCE: StudentDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE students ADD COLUMN supabaseId TEXT"
                )

                db.execSQL(
                    """
                    ALTER TABLE students
                    ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    ALTER TABLE students
                    ADD COLUMN passwordHashed INTEGER NOT NULL DEFAULT 0
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): StudentDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    StudentDatabase::class.java,
                    "student_app_db"
                )
                    .addMigrations(
                        MIGRATION_2_3,
                        MIGRATION_3_4
                    )
                    // Ancienne base sans chemin de migration (ex. version 1) :
                    // la base locale n'est qu'un cache, on la recrée au lieu
                    // de planter (« A migration from 1 to 4 was required »).
                    // Les comptes restent sur Supabase.
                    // (ne pas ajouter fallbackToDestructiveMigrationOnDowngrade :
                    //  il réactive requireMigration et annule cette ligne)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also {
                        INSTANCE = it
                    }
            }
        }
    }
}
