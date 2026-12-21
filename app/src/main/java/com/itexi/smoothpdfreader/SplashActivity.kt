package com.itexi.smoothpdfreader

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    private var noNetworkDialog: Dialog? = null
    private var isProgressStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_splash)

        checkNetworkAndStart()
    }

    override fun onResume() {
        super.onResume()
        if (!isProgressStarted) {
            checkNetworkAndStart()
        }
    }

    private fun checkNetworkAndStart() {
        if (!NetworkUtils.isNetworkAvailable(this)) {
            showNoNetworkDialog()
        } else {
            noNetworkDialog?.dismiss()
            startSplashProgress()
        }
    }

    private fun showNoNetworkDialog() {
        if (noNetworkDialog?.isShowing == true) return

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(R.layout.dialog_no_network)
        dialog.setCancelable(false)
        dialog.findViewById<View>(R.id.btnRetryNetwork).setOnClickListener {
            if (NetworkUtils.isNetworkAvailable(this)) {
                dialog.dismiss()
                startSplashProgress()
            } else {
                Toast.makeText(this, R.string.network_required_title, Toast.LENGTH_SHORT).show()
            }
        }
        noNetworkDialog = dialog
        dialog.show()
    }

    private fun startSplashProgress() {
        if (isProgressStarted) return
        isProgressStarted = true

        CloudSyncManager.registerInstallIfNeeded(this)

        val progressBar: ProgressBar = findViewById(R.id.splashProgress)
        val handler = Handler(Looper.getMainLooper())
        var progressStatus = 0

        Thread {
            while (progressStatus < 100) {
                progressStatus += 5
                handler.post {
                    progressBar.progress = progressStatus
                }
                try {
                    Thread.sleep(100)
                } catch (e: InterruptedException) {
                    e.printStackTrace()
                }
            }

            val prefs = getSharedPreferences("AppPrefs", MODE_PRIVATE)
            val isSubscribed = prefs.getBoolean("is_subscribed", false)

            val targetActivity = if (isSubscribed) MainActivity::class.java else SubscriptionActivity::class.java
            startActivity(Intent(this@SplashActivity, targetActivity))
            finish()
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        noNetworkDialog?.dismiss()
    }
}
