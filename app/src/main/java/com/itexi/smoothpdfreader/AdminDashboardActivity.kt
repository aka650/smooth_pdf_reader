package com.itexi.smoothpdfreader

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminDashboardActivity : AppCompatActivity() {

    private val PREFS_NAME = "AppPrefs"
    private var isAdminAuthenticated = false

    private lateinit var rvRequests: RecyclerView
    private lateinit var tvNoRequests: TextView
    private lateinit var tvLastUpdated: TextView
    private var requestList = mutableListOf<UserRequest>()
    private lateinit var adapter: UserRequestAdapter

    private val autoRefreshHandler = Handler(Looper.getMainLooper())
    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            if (isAdminAuthenticated) {
                refreshDashboardData()
                autoRefreshHandler.postDelayed(this, 30000) // Auto-refresh every 30 seconds
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_admin_dashboard)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        findViewById<ImageView>(R.id.ivBack).setOnClickListener { finish() }
        tvLastUpdated = findViewById(R.id.tvLastUpdated)

        findViewById<ImageView>(R.id.ivRefresh).setOnClickListener {
            if (isAdminAuthenticated) {
                Toast.makeText(this, "Refreshing Live Analytics...", Toast.LENGTH_SHORT).show()
                refreshDashboardData()
            }
        }

        setupUserRequests()
        setupPremiumControls()

        findViewById<TextView>(R.id.btnAddSampleReq).setOnClickListener {
            addSampleRequest()
        }

        // Admin Security Check
        promptAdminAuthPin()
    }

    private fun promptAdminAuthPin() {
        val input = EditText(this).apply {
            hint = "Enter Admin PIN (Default: 1234)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(60, 20, 60, 0)
            layoutParams = lp
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Admin Security Authentication")
            .setMessage("Please enter the Admin Security PIN to access Analytics:")
            .setView(container)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setPositiveButton("Authenticate") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin == "1234" || pin == "8888") {
                    isAdminAuthenticated = true
                    Toast.makeText(this, "Admin Authenticated", Toast.LENGTH_SHORT).show()
                    refreshDashboardData()
                    startAutoRefresh()
                } else {
                    Toast.makeText(this, "Invalid PIN. Access Denied.", Toast.LENGTH_LONG).show()
                    finish()
                }
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (isAdminAuthenticated) {
            refreshDashboardData()
            startAutoRefresh()
        }
    }

    override fun onPause() {
        super.onPause()
        stopAutoRefresh()
    }

    private fun startAutoRefresh() {
        stopAutoRefresh()
        autoRefreshHandler.postDelayed(autoRefreshRunnable, 30000)
    }

    private fun stopAutoRefresh() {
        autoRefreshHandler.removeCallbacks(autoRefreshRunnable)
    }

    private fun refreshDashboardData() {
        setupAnalyticsStats()
        loadUserRequests()
        updateLastUpdatedTime()
    }

    private fun updateLastUpdatedTime() {
        val sdf = SimpleDateFormat("hh:mm:ss a", Locale.getDefault())
        tvLastUpdated.text = "Last updated: " + sdf.format(Date())
    }

    private fun setupAnalyticsStats() {
        CloudSyncManager.fetchAnalyticsStats(this) { totalUsers, scansToday, proUsers, activeNow ->
            findViewById<TextView>(R.id.tvTotalUsers).text = String.format(Locale.getDefault(), "%,d", totalUsers)
            findViewById<TextView>(R.id.tvTotalScans).text = String.format(Locale.getDefault(), "%,d", scansToday)
            findViewById<TextView>(R.id.tvProUsers).text = String.format(Locale.getDefault(), "%,d", proUsers)
            findViewById<TextView>(R.id.tvActiveNow).text = activeNow.toString()
        }
    }

    private fun setupPremiumControls() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        val switchProMode: SwitchMaterial = findViewById(R.id.switchProMode)
        switchProMode.isChecked = prefs.getBoolean("is_subscribed", false)
        switchProMode.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("is_subscribed", isChecked).apply()
            setupAnalyticsStats()
            Toast.makeText(this, if (isChecked) "Pro / Premium Mode Enabled" else "Pro Mode Disabled", Toast.LENGTH_SHORT).show()
        }

        val switchAdMobAds: SwitchMaterial = findViewById(R.id.switchAdMobAds)
        switchAdMobAds.isChecked = prefs.getBoolean("ads_enabled", true)
        switchAdMobAds.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("ads_enabled", isChecked).apply()
            Toast.makeText(this, if (isChecked) "AdMob Ads Enabled" else "AdMob Ads Disabled", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupUserRequests() {
        rvRequests = findViewById(R.id.rvUserRequests)
        tvNoRequests = findViewById(R.id.tvNoRequests)
        rvRequests.layoutManager = LinearLayoutManager(this)

        adapter = UserRequestAdapter(requestList) { request ->
            showStatusDialog(request)
        }
        rvRequests.adapter = adapter
    }

    private fun loadUserRequests() {
        CloudSyncManager.fetchLiveRequirements { cloudList ->
            requestList.clear()
            if (cloudList.isNotEmpty()) {
                requestList.addAll(cloudList)
            }
            adapter.notifyDataSetChanged()
            updateEmptyState()
        }
    }

    private fun addSampleRequest() {
        val userName = "Play Store User #${requestList.size + 101}"
        val msg = "Requirement: Add option to merge multiple PDF files directly into one document."

        CloudSyncManager.submitRequirement(this, userName, msg) { success ->
            if (success) {
                Toast.makeText(this, "New user requirement submitted live!", Toast.LENGTH_SHORT).show()
                loadUserRequests()
            }
        }
    }

    private fun showStatusDialog(request: UserRequest) {
        val statuses = arrayOf("Open", "In Progress", "Resolved")
        MaterialAlertDialogBuilder(this)
            .setTitle("Update Status for ${request.id}")
            .setItems(statuses) { _, which ->
                val newStatus = statuses[which]
                request.status = newStatus
                adapter.notifyDataSetChanged()
                CloudSyncManager.updateTicketStatus(request.id, newStatus) { success ->
                    if (success) {
                        Toast.makeText(this, "Requirement status updated live on cloud!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateEmptyState() {
        if (requestList.isEmpty()) {
            rvRequests.visibility = View.GONE
            tvNoRequests.visibility = View.VISIBLE
        } else {
            rvRequests.visibility = View.VISIBLE
            tvNoRequests.visibility = View.GONE
        }
    }

    data class UserRequest(
        val id: String,
        val userName: String,
        val message: String,
        val date: String,
        var status: String
    )

    private class UserRequestAdapter(
        private val list: List<UserRequest>,
        private val onStatusClick: (UserRequest) -> Unit
    ) : RecyclerView.Adapter<UserRequestAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvUserName: TextView = view.findViewById(R.id.tvUserName)
            val tvStatusChip: TextView = view.findViewById(R.id.tvStatusChip)
            val tvRequestMsg: TextView = view.findViewById(R.id.tvRequestMsg)
            val tvRequestDate: TextView = view.findViewById(R.id.tvRequestDate)
            val btnSolveStatus: MaterialButton = view.findViewById(R.id.btnSolveStatus)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_user_request, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val req = list[position]
            holder.tvUserName.text = req.userName
            holder.tvRequestMsg.text = req.message
            holder.tvRequestDate.text = req.date
            holder.tvStatusChip.text = req.status

            when (req.status) {
                "Resolved" -> {
                    holder.tvStatusChip.setTextColor(Color.parseColor("#10B981"))
                    holder.tvStatusChip.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3310B981"))
                }
                "In Progress" -> {
                    holder.tvStatusChip.setTextColor(Color.parseColor("#3B82F6"))
                    holder.tvStatusChip.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#333B82F6"))
                }
                else -> {
                    holder.tvStatusChip.setTextColor(Color.parseColor("#EF4444"))
                    holder.tvStatusChip.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#33EF4444"))
                }
            }

            holder.btnSolveStatus.setOnClickListener { onStatusClick(req) }
        }

        override fun getItemCount() = list.size
    }
}
