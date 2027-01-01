package com.example.studentapp

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.example.studentapp.ui.StudentSession
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationView
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    /** Toutes les destinations de l'espace étudiant. */
    enum class Destination { HOME, COURSES, GRADES, NOTIFICATIONS, PROFILE, TIMETABLE, ABSENCES, TASKS }

    private lateinit var bottomNav: BottomNavigationView
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navView: NavigationView
    private var isSyncingBottomNav = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bottomNav = findViewById(R.id.bottomNav)
        drawerLayout = findViewById(R.id.drawerLayout)
        navView = findViewById(R.id.navView)

        if (savedInstanceState == null) {
            openFragment(HomeFragment(), addToBackStack = false)
        }

        bottomNav.setOnItemSelectedListener { item ->
            if (isSyncingBottomNav) return@setOnItemSelectedListener true
            val fragment = when (item.itemId) {
                R.id.nav_home -> HomeFragment()
                R.id.nav_courses -> CoursesFragment()
                R.id.nav_grades -> GradesFragment()
                R.id.nav_notifications -> NotificationsFragment()
                R.id.nav_profile -> ProfileFragment()
                else -> return@setOnItemSelectedListener false
            }
            supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
            openFragment(fragment, addToBackStack = false)
            true
        }
        bottomNav.setOnItemReselectedListener { /* rien : évite de recharger l'écran */ }

        setupDrawer()

        supportFragmentManager.addOnBackStackChangedListener { syncSelection() }
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                    if (f.id == R.id.nav_host_fragment) syncSelection()
                }
            },
            false
        )

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    drawerLayout.isDrawerOpen(GravityCompat.START) ->
                        drawerLayout.closeDrawer(GravityCompat.START)

                    supportFragmentManager.backStackEntryCount > 0 ->
                        supportFragmentManager.popBackStack()

                    currentFragment() !is HomeFragment ->
                        navigate(Destination.HOME)

                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    // ================= NAVIGATION =================

    fun navigate(destination: Destination) {
        val tabId = when (destination) {
            Destination.HOME -> R.id.nav_home
            Destination.COURSES -> R.id.nav_courses
            Destination.GRADES -> R.id.nav_grades
            Destination.NOTIFICATIONS -> R.id.nav_notifications
            Destination.PROFILE -> R.id.nav_profile
            else -> null
        }
        if (tabId != null) {
            bottomNav.selectedItemId = tabId
            if (bottomNav.selectedItemId == tabId && currentFragmentMatches(destination).not()) {
                // Onglet déjà sélectionné mais un écran secondaire est affiché
                supportFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
            }
            return
        }
        val fragment = when (destination) {
            Destination.TIMETABLE -> TimetableFragment()
            Destination.ABSENCES -> AbsencesFragment()
            Destination.TASKS -> TasksFragment()
            else -> return
        }
        openFragment(fragment, addToBackStack = true)
    }

    fun openFragment(fragment: Fragment, addToBackStack: Boolean = true) {
        val transaction = supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                android.R.anim.fade_in, android.R.anim.fade_out,
                android.R.anim.fade_in, android.R.anim.fade_out
            )
            .replace(R.id.nav_host_fragment, fragment)
        if (addToBackStack) transaction.addToBackStack(null)
        transaction.commit()
    }

    /** Retour depuis un écran secondaire (bouton flèche des en-têtes). */
    fun goBack() {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack()
        } else {
            navigate(Destination.HOME)
        }
    }

    fun openDrawer() = drawerLayout.openDrawer(GravityCompat.START)

    fun logout() {
        lifecycleScope.launch {
            SupabaseClient.signOut()
            startActivity(
                Intent(this@MainActivity, LoginActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
            )
        }
    }

    // ================= MENU LATÉRAL =================

    private fun setupDrawer() {
        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            when (item.itemId) {
                R.id.drawer_home -> navigate(Destination.HOME)
                R.id.drawer_timetable -> navigate(Destination.TIMETABLE)
                R.id.drawer_grades -> navigate(Destination.GRADES)
                R.id.drawer_absences -> navigate(Destination.ABSENCES)
                R.id.drawer_courses -> navigate(Destination.COURSES)
                R.id.drawer_tasks -> navigate(Destination.TASKS)
                R.id.drawer_notifications -> navigate(Destination.NOTIFICATIONS)
                R.id.drawer_logout -> logout()
            }
            true
        }

        refreshDrawerHeader()
    }

    /** Nom affiché dans le menu latéral (rappelé après modification du profil). */
    fun refreshDrawerHeader() {
        val header = navView.getHeaderView(0)
        lifecycleScope.launch {
            val info = StudentSession.load(this@MainActivity)
            header.findViewById<TextView>(R.id.drawerAvatar).text = info.initials
            header.findViewById<TextView>(R.id.drawerName).text = info.fullName
            header.findViewById<TextView>(R.id.drawerSubtitle).text = "Étudiant en ${info.level}"
        }
    }

    // ================= SYNCHRONISATION =================

    private fun currentFragment(): Fragment? =
        supportFragmentManager.findFragmentById(R.id.nav_host_fragment)

    private fun currentFragmentMatches(destination: Destination): Boolean = when (destination) {
        Destination.HOME -> currentFragment() is HomeFragment
        Destination.COURSES -> currentFragment() is CoursesFragment
        Destination.GRADES -> currentFragment() is GradesFragment
        Destination.NOTIFICATIONS -> currentFragment() is NotificationsFragment
        Destination.PROFILE -> currentFragment() is ProfileFragment
        else -> false
    }

    private fun syncSelection() {
        val fragment = currentFragment() ?: return
        val tabId = when (fragment) {
            is HomeFragment -> R.id.nav_home
            is CoursesFragment -> R.id.nav_courses
            is GradesFragment -> R.id.nav_grades
            is NotificationsFragment -> R.id.nav_notifications
            is ProfileFragment -> R.id.nav_profile
            else -> null
        }
        if (tabId != null && bottomNav.selectedItemId != tabId) {
            isSyncingBottomNav = true
            bottomNav.selectedItemId = tabId
            isSyncingBottomNav = false
        }

        val drawerId = when (fragment) {
            is HomeFragment -> R.id.drawer_home
            is TimetableFragment -> R.id.drawer_timetable
            is GradesFragment -> R.id.drawer_grades
            is AbsencesFragment -> R.id.drawer_absences
            is CoursesFragment -> R.id.drawer_courses
            is TasksFragment -> R.id.drawer_tasks
            is NotificationsFragment -> R.id.drawer_notifications
            else -> null
        }
        drawerId?.let { navView.setCheckedItem(it) }
    }
}
