package com.itexi.smoothpdfreader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SubscriptionActivity : AppCompatActivity() {

    private var selectedPlan: String? = null
    private lateinit var btnContinue: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_subscription)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        val cvFreeTrial: CardView = findViewById(R.id.cvFreeTrial)
        val cvMonthly: CardView = findViewById(R.id.cvMonthly)
        val cvYearly: CardView = findViewById(R.id.cvYearly)
        btnContinue = findViewById(R.id.btnContinue)

        cvFreeTrial.setOnClickListener {
            selectPlan("FREE")
            // Launch Play Store for rating
            val uri = Uri.parse("market://details?id=$packageName")
            val rateIntent = Intent(Intent.ACTION_VIEW, uri)
            try {
                startActivity(rateIntent)
            } catch (e: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
            }
        }

        cvMonthly.setOnClickListener { selectPlan("MONTHLY") }
        cvYearly.setOnClickListener { selectPlan("YEARLY") }

        btnContinue.setOnClickListener {
            saveChoiceAndEnter()
        }
    }

    private fun selectPlan(plan: String) {
        selectedPlan = plan
        btnContinue.isEnabled = true
        
        // Reset backgrounds
        findViewById<CardView>(R.id.cvFreeTrial).setCardBackgroundColor(android.graphics.Color.parseColor("#1A1A1A"))
        findViewById<CardView>(R.id.cvMonthly).setCardBackgroundColor(android.graphics.Color.parseColor("#1A1A1A"))
        findViewById<CardView>(R.id.cvYearly).setCardBackgroundColor(android.graphics.Color.parseColor("#1A1A1A"))

        // Highlight selected
        val activeColor = android.graphics.Color.parseColor("#33E53935") // Soft red highlight
        when(plan) {
            "FREE" -> findViewById<CardView>(R.id.cvFreeTrial).setCardBackgroundColor(activeColor)
            "MONTHLY" -> findViewById<CardView>(R.id.cvMonthly).setCardBackgroundColor(activeColor)
            "YEARLY" -> findViewById<CardView>(R.id.cvYearly).setCardBackgroundColor(activeColor)
        }
    }

    private fun saveChoiceAndEnter() {
        val prefs = getSharedPreferences("AppPrefs", MODE_PRIVATE)
        prefs.edit().putBoolean("is_subscribed", true).apply()
        
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
