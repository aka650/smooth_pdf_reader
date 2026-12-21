package com.itexi.smoothpdfreader

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.util.Log
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial

class SettingsActivity : AppCompatActivity() {

    private val PREFS_NAME = "AppPrefs"
    private val KEY_PAGE_SIZE = "pageSize"
    private val KEY_IMAGE_QUALITY = "imageQuality"

    private val folderPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let {
                // In a real app, you'd save this Uri and use takePersistableUriPermission
                Toast.makeText(this, "Save location updated!", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_settings)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        findViewById<ImageView>(R.id.ivBack).setOnClickListener {
            finish()
        }

        // Hidden Trigger for Admin Dashboard: Long press the "Settings" title
        findViewById<View>(R.id.clHeader).setOnLongClickListener {
            startActivity(Intent(this, AdminDashboardActivity::class.java))
            true
        }

        setupSettings()
        setupBannerAd()
    }

    private fun setupBannerAd(unitId: String = "ca-app-pub-7198811707841035/8735609752") {
        MobileAds.initialize(this) {}
        val container = findViewById<FrameLayout>(R.id.adContainerView) ?: return
        container.removeAllViews()

        val adView = AdView(this).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = unitId
        }
        container.addView(adView)

        adView.adListener = object : AdListener() {
            override fun onAdFailedToLoad(adError: LoadAdError) {
                Log.e("AdMob", "Settings Banner ad ($unitId) failed to load: ${adError.message} (Code: ${adError.code})")
                if (unitId != "ca-app-pub-3940256099942544/6300978111") {
                    Log.d("AdMob", "Fallback: Loading Test Banner Ad Unit ID...")
                    setupBannerAd("ca-app-pub-3940256099942544/6300978111")
                }
            }
            override fun onAdLoaded() {
                Log.d("AdMob", "Settings Banner ad ($unitId) loaded successfully!")
            }
        }

        val adRequest = AdRequest.Builder().build()
        adView.loadAd(adRequest)
    }

    private fun setupSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val tvPageSizeValue = findViewById<TextView>(R.id.tvPageSizeValue)
        val tvImageQualityValue = findViewById<TextView>(R.id.tvImageQualityValue)

        // Load saved values
        tvPageSizeValue.text = prefs.getString(KEY_PAGE_SIZE, "A4")
        tvImageQualityValue.text = prefs.getString(KEY_IMAGE_QUALITY, "High")

        // Dark Theme Toggle
        val switchDarkTheme = findViewById<SwitchMaterial>(R.id.switchDarkTheme)
        switchDarkTheme.isChecked = AppCompatDelegate.getDefaultNightMode() == AppCompatDelegate.MODE_NIGHT_YES
        switchDarkTheme.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
        }

        // Action Rows
        findViewById<View>(R.id.rowSaveLocation).setOnClickListener {
            folderPickerLauncher.launch(null)
        }
        
        findViewById<View>(R.id.rowPageSize).setOnClickListener {
            val sizes = arrayOf("A4", "A3", "Letter", "Legal", "Jumbo")
            MaterialAlertDialogBuilder(this)
                .setTitle("Select Page Size")
                .setItems(sizes) { _, which ->
                    val selected = sizes[which]
                    prefs.edit().putString(KEY_PAGE_SIZE, selected).apply()
                    tvPageSizeValue.text = selected
                    Toast.makeText(this, "Page size set to: $selected", Toast.LENGTH_SHORT).show()
                }
                .show()
        }
        
        findViewById<View>(R.id.rowImageQuality).setOnClickListener {
            val qualities = arrayOf("Low", "Medium", "High", "Maximum")
            MaterialAlertDialogBuilder(this)
                .setTitle("Select Image Quality")
                .setItems(qualities) { _, which ->
                    val selected = qualities[which]
                    prefs.edit().putString(KEY_IMAGE_QUALITY, selected).apply()
                    tvImageQualityValue.text = selected
                    Toast.makeText(this, "Quality set to: $selected", Toast.LENGTH_SHORT).show()
                }
                .show()
        }

        findViewById<View>(R.id.rowRate).setOnClickListener {
            val uri = Uri.parse("market://details?id=$packageName")
            val rateIntent = Intent(Intent.ACTION_VIEW, uri)
            try {
                startActivity(rateIntent)
            } catch (e: Exception) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
            }
        }

        findViewById<View>(R.id.rowShare).setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND)
            shareIntent.type = "text/plain"
            val shareMessage = "Check out this amazing Photo to PDF Scanner app! \n\nhttps://play.google.com/store/apps/details?id=$packageName"
            shareIntent.putExtra(Intent.EXTRA_TEXT, shareMessage)
            startActivity(Intent.createChooser(shareIntent, "Share app via"))
        }

        findViewById<View>(R.id.rowPrivacy).setOnClickListener {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }

        findViewById<View>(R.id.rowSubmitRequirement)?.setOnClickListener {
            showSubmitRequirementDialog()
        }
    }

    private fun showSubmitRequirementDialog() {
        val input = EditText(this)
        input.hint = "Type your requirement, feature request or issue..."
        input.setLines(4)
        input.gravity = android.view.Gravity.TOP

        val container = android.widget.LinearLayout(this)
        container.orientation = android.widget.LinearLayout.VERTICAL
        val lp = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(60, 20, 60, 0)
        input.layoutParams = lp
        container.addView(input)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.submit_requirement)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton("Submit") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    saveUserRequirement(text)
                    Toast.makeText(this, "Requirement submitted to Admin!", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun saveUserRequirement(msg: String) {
        val userName = "User #${(1000..9999).random()}"
        CloudSyncManager.submitRequirement(this, userName, msg) { success ->
            if (success) {
                Toast.makeText(this, "Requirement submitted live to Admin!", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Requirement saved locally!", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
