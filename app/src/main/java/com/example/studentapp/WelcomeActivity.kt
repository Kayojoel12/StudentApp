package com.example.studentapp

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/** Écran d'accueil affiché au lancement, avant la connexion. */
class WelcomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_welcome)

        // Petite animation d'entrée
        listOf(R.id.welcomeLogo, R.id.welcomeTitle, R.id.welcomeTagline, R.id.welcomeSubtitle)
            .forEachIndexed { index, id ->
                findViewById<android.view.View>(id).apply {
                    alpha = 0f
                    translationY = 24f * resources.displayMetrics.density
                    animate().alpha(1f).translationY(0f)
                        .setStartDelay(80L * index).setDuration(450).start()
                }
            }

        findViewById<MaterialButton>(R.id.btnStart).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }
}
