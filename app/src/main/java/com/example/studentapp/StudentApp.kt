package com.example.studentapp

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.studentapp.data.StudentDatabase
import com.example.studentapp.data.StudentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class StudentApp : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: StudentDatabase by lazy {
        StudentDatabase.getInstance(this)
    }

    val repository: StudentRepository by lazy {
        StudentRepository(database.studentDao())
    }

    override fun onCreate() {
        super.onCreate()

        registerActivityLifecycleCallbacks(SystemBarsInsetsHandler)

        // Active Room et importe assets/users.csv si la table est vide
        applicationScope.launch {
            runCatching {
                assets.open("users.csv").use { inputStream ->
                    repository.importStudentsFromCsvIfEmpty(inputStream)
                }
            }
        }
    }

    /**
     * Android 15+ impose l'affichage edge-to-edge : sans traitement, le contenu
     * passe sous la barre d'état et la barre de navigation.
     * Ce gestionnaire applique, pour chaque écran, des marges égales aux barres
     * système (et au clavier) et garde des icônes de barre d'état sombres.
     */
    private object SystemBarsInsetsHandler : ActivityLifecycleCallbacks {

        override fun onActivityPostCreated(activity: Activity, savedInstanceState: Bundle?) {
            val window = activity.window
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }

            val content = activity.findViewById<View>(android.R.id.content) ?: return
            ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
                val bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsetsCompat.CONSUMED
            }
            ViewCompat.requestApplyInsets(content)
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
