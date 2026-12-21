package com.itexi.smoothpdfreader

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

object CloudSyncManager {

    private const val PREFS_NAME = "CloudSyncPrefs"
    private const val KEY_INSTALLATION_ID = "installation_id"
    private const val KEY_IS_REGISTERED = "is_registered"
    private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
    private const val FIREBASE_DATABASE_URL = "https://smoothpdfreader-default-rtdb.firebaseio.com"

    fun getInstallationId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var id = prefs.getString(KEY_INSTALLATION_ID, null)
        if (id == null) {
            id = "INST_" + UUID.randomUUID().toString().replace("-", "").take(12)
            prefs.edit().putString(KEY_INSTALLATION_ID, id).apply()
            Log.d("CloudSync", "Generated new unique Installation ID: $id")
        }
        return id
    }

    fun registerInstallIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isRegistered = prefs.getBoolean(KEY_IS_REGISTERED, false)
        val installationId = getInstallationId(context)
        val isPro = context.getSharedPreferences("AppPrefs", Context.MODE_PRIVATE).getBoolean("is_subscribed", false)

        thread {
            try {
                val now = System.currentTimeMillis()
                if (!isRegistered) {
                    val userObj = JSONObject().apply {
                        put("installation_id", installationId)
                        put("first_open_at", now)
                        put("app_version", "1.0")
                        put("platform", "Android")
                        put("subscription_status", if (isPro) "PRO" else "FREE")
                        put("last_active_at", now)
                        put("model", android.os.Build.MODEL)
                    }

                    // Write user record to Firebase under /users/{installation_id}.json
                    val success = sendHttpPut("$FIREBASE_DATABASE_URL/users/$installationId.json", userObj.toString())

                    if (success) {
                        prefs.edit().putBoolean(KEY_IS_REGISTERED, true).apply()
                        Log.d("CloudSync", "Firebase confirmed registration SUCCESS for device: $installationId")

                        if (isPro) {
                            recordSubscription(installationId, "pro_plan", "INIT_" + installationId.take(6), 365)
                        }
                    } else {
                        Log.e("CloudSync", "Firebase write failed for device registration: $installationId")
                    }
                } else {
                    // Re-open: Preserve first_open_at and update only last_active_at and subscription_status via PATCH
                    val updateObj = JSONObject().apply {
                        put("last_active_at", now)
                        put("subscription_status", if (isPro) "PRO" else "FREE")
                    }
                    sendHttpPatch("$FIREBASE_DATABASE_URL/users/$installationId.json", updateObj.toString())
                    Log.d("CloudSync", "Preserved first_open_at and updated last_active_at for: $installationId")
                }

                startOrUpdateSession(context)
            } catch (e: Exception) {
                Log.e("CloudSync", "Error registering install: ${e.message}")
            }
        }
    }

    fun startOrUpdateSession(context: Context) {
        val userId = getInstallationId(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var sessionId = prefs.getString(KEY_ACTIVE_SESSION_ID, null)
        val now = System.currentTimeMillis()

        thread {
            try {
                if (sessionId == null) {
                    sessionId = "SESS_" + UUID.randomUUID().toString().replace("-", "").take(12)
                    prefs.edit().putString(KEY_ACTIVE_SESSION_ID, sessionId).apply()

                    val sessionObj = JSONObject().apply {
                        put("session_id", sessionId)
                        put("user_id", userId)
                        put("session_start", now)
                        put("last_heartbeat", now)
                    }
                    sendHttpPut("$FIREBASE_DATABASE_URL/user_sessions/$sessionId.json", sessionObj.toString())
                } else {
                    val heartbeatObj = JSONObject().apply {
                        put("last_heartbeat", now)
                    }
                    sendHttpPatch("$FIREBASE_DATABASE_URL/user_sessions/$sessionId.json", heartbeatObj.toString())
                }

                // Update user last active
                val userActiveObj = JSONObject().apply {
                    put("last_active_at", now)
                }
                sendHttpPatch("$FIREBASE_DATABASE_URL/users/$userId.json", userActiveObj.toString())
            } catch (e: Exception) {
                Log.e("CloudSync", "Error updating session: ${e.message}")
            }
        }
    }

    fun endSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val sessionId = prefs.getString(KEY_ACTIVE_SESSION_ID, null) ?: return
        val now = System.currentTimeMillis()

        thread {
            try {
                val endObj = JSONObject().apply {
                    put("session_end", now)
                    put("last_heartbeat", now - (10 * 60 * 1000))
                }
                sendHttpPatch("$FIREBASE_DATABASE_URL/user_sessions/$sessionId.json", endObj.toString())
                prefs.edit().remove(KEY_ACTIVE_SESSION_ID).apply()
            } catch (e: Exception) {
                Log.e("CloudSync", "Error ending session: ${e.message}")
            }
        }
    }

    fun logScanEvent(context: Context, scanType: String = "DOCUMENT_SCAN") {
        val userId = getInstallationId(context)
        val now = System.currentTimeMillis()
        val scanId = "SCAN_" + UUID.randomUUID().toString().replace("-", "").take(12)

        thread {
            try {
                val scanObj = JSONObject().apply {
                    put("scan_id", scanId)
                    put("user_id", userId)
                    put("scan_type", scanType)
                    put("created_at", now)
                    put("scan_status", "SUCCESS")
                }
                val success = sendHttpPut("$FIREBASE_DATABASE_URL/scan_events/$scanId.json", scanObj.toString())
                if (success) {
                    Log.d("CloudSync", "Logged scan event successfully: $scanId")
                }
            } catch (e: Exception) {
                Log.e("CloudSync", "Error logging scan event: ${e.message}")
            }
        }
    }

    fun recordSubscription(userId: String, productId: String, purchaseToken: String, durationDays: Int = 30) {
        thread {
            try {
                val now = System.currentTimeMillis()
                val expiryMs = now + (durationDays * 24 * 60 * 60 * 1000L)
                val subId = "SUB_" + UUID.randomUUID().toString().replace("-", "").take(12)

                val subObj = JSONObject().apply {
                    put("subscription_id", subId)
                    put("user_id", userId)
                    put("product_id", productId)
                    put("purchase_token_reference", purchaseToken)
                    put("purchase_status", "VERIFIED")
                    put("start_date", now)
                    put("expiry_date", expiryMs)
                }
                val success = sendHttpPut("$FIREBASE_DATABASE_URL/subscriptions/$subId.json", subObj.toString())
                if (success) {
                    val userProObj = JSONObject().apply {
                        put("subscription_status", "PRO")
                    }
                    sendHttpPatch("$FIREBASE_DATABASE_URL/users/$userId.json", userProObj.toString())
                    Log.d("CloudSync", "Recorded verified subscription for user: $userId")
                }
            } catch (e: Exception) {
                Log.e("CloudSync", "Error recording subscription: ${e.message}")
            }
        }
    }

    fun submitRequirement(context: Context, userName: String, message: String, callback: (Boolean) -> Unit) {
        val userId = getInstallationId(context)
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        val ticketId = "REQ_" + UUID.randomUUID().toString().replace("-", "").take(12)

        val ticketObj = JSONObject().apply {
            put("id", ticketId)
            put("user_id", userId)
            put("userName", userName)
            put("message", message)
            put("date", sdf.format(Date()))
            put("status", "Open")
            put("timestamp", System.currentTimeMillis())
        }

        thread {
            val success = sendHttpPut("$FIREBASE_DATABASE_URL/requirements/$ticketId.json", ticketObj.toString())
            if (success) {
                Log.d("CloudSync", "Submitted support ticket successfully: $ticketId")
            }
            Handler(Looper.getMainLooper()).post { callback(success) }
        }
    }

    fun updateTicketStatus(ticketId: String, newStatus: String, callback: (Boolean) -> Unit) {
        thread {
            val statusObj = JSONObject().apply { put("status", newStatus) }
            val success = sendHttpPatch("$FIREBASE_DATABASE_URL/requirements/$ticketId.json", statusObj.toString())
            if (success) {
                Log.d("CloudSync", "Updated ticket $ticketId status to: $newStatus")
            }
            Handler(Looper.getMainLooper()).post { callback(success) }
        }
    }

    fun fetchAnalyticsStats(context: Context, callback: (totalUsers: Int, scansToday: Int, proUsers: Int, activeNow: Int) -> Unit) {
        thread {
            var totalUsers = 0
            var scansToday = 0
            var proUsers = 0
            var activeNow = 0

            val now = System.currentTimeMillis()

            val midnightCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val midnightTodayMs = midnightCal.timeInMillis
            val fiveMinsAgoMs = now - (5 * 60 * 1000)

            try {
                // 1. Query /users.json and count exact number of installation keys
                val usersResponse = sendHttpGet("$FIREBASE_DATABASE_URL/users.json")
                if (usersResponse != null && usersResponse != "null" && usersResponse.trim().startsWith("{")) {
                    val usersObj = JSONObject(usersResponse)
                    totalUsers = usersObj.length()

                    usersObj.keys().forEach { key ->
                        val u = usersObj.optJSONObject(key)
                        if (u != null) {
                            val lastActive = u.optLong("last_active_at", 0)
                            if (lastActive >= fiveMinsAgoMs) {
                                activeNow++
                            }
                            val subStatus = u.optString("subscription_status", "FREE")
                            if (subStatus == "PRO") {
                                proUsers++
                            }
                        }
                    }
                    Log.d("CloudSync", "Firebase /users count: $totalUsers, Active: $activeNow, Pro: $proUsers")
                } else {
                    Log.d("CloudSync", "Firebase /users node is empty or null")
                }

                // 2. Query /scan_events.json created >= Today Midnight
                val scansResponse = sendHttpGet("$FIREBASE_DATABASE_URL/scan_events.json")
                if (scansResponse != null && scansResponse != "null" && scansResponse.trim().startsWith("{")) {
                    val scansObj = JSONObject(scansResponse)
                    var todayCount = 0
                    scansObj.keys().forEach { key ->
                        val s = scansObj.optJSONObject(key)
                        if (s != null && s.optString("scan_status", "") == "SUCCESS") {
                            val createdAt = s.optLong("created_at", 0)
                            if (createdAt >= midnightTodayMs) {
                                todayCount++
                            }
                        }
                    }
                    scansToday = todayCount
                } else {
                    val localScans = context.getSharedPreferences("AppPrefs", Context.MODE_PRIVATE).getInt("local_scans_count", 0)
                    scansToday = localScans
                }

                // 3. Query /subscriptions.json for verified active subscriptions
                val subsResponse = sendHttpGet("$FIREBASE_DATABASE_URL/subscriptions.json")
                if (subsResponse != null && subsResponse != "null" && subsResponse.trim().startsWith("{")) {
                    val subsObj = JSONObject(subsResponse)
                    var activeProCount = 0
                    subsObj.keys().forEach { key ->
                        val sub = subsObj.optJSONObject(key)
                        if (sub != null) {
                            val status = sub.optString("purchase_status", "")
                            val expiry = sub.optLong("expiry_date", 0)
                            if (status == "VERIFIED" && expiry > now) {
                                activeProCount++
                            }
                        }
                    }
                    proUsers = maxOf(proUsers, activeProCount)
                }

                // 4. Query /user_sessions.json for active sessions in last 5 minutes
                val sessionsResponse = sendHttpGet("$FIREBASE_DATABASE_URL/user_sessions.json")
                if (sessionsResponse != null && sessionsResponse != "null" && sessionsResponse.trim().startsWith("{")) {
                    val sessionsObj = JSONObject(sessionsResponse)
                    var activeSessionCount = 0
                    sessionsObj.keys().forEach { key ->
                        val sess = sessionsObj.optJSONObject(key)
                        if (sess != null) {
                            val lastHeartbeat = sess.optLong("last_heartbeat", 0)
                            if (lastHeartbeat >= fiveMinsAgoMs) {
                                activeSessionCount++
                            }
                        }
                    }
                    activeNow = maxOf(activeNow, activeSessionCount)
                }

            } catch (e: Exception) {
                Log.e("CloudSync", "Error calculating analytics stats: ${e.message}")
            }

            Handler(Looper.getMainLooper()).post {
                callback(totalUsers, scansToday, proUsers, activeNow)
            }
        }
    }

    fun fetchLiveRequirements(callback: (List<AdminDashboardActivity.UserRequest>) -> Unit) {
        thread {
            val list = mutableListOf<AdminDashboardActivity.UserRequest>()
            try {
                val jsonResponse = sendHttpGet("$FIREBASE_DATABASE_URL/requirements.json")
                if (jsonResponse != null && jsonResponse != "null" && jsonResponse.trim().startsWith("{")) {
                    val rootObj = JSONObject(jsonResponse)
                    rootObj.keys().forEach { key ->
                        val reqObj = rootObj.optJSONObject(key)
                        if (reqObj != null) {
                            list.add(
                                AdminDashboardActivity.UserRequest(
                                    id = reqObj.optString("id", key),
                                    userName = reqObj.optString("userName", "User"),
                                    message = reqObj.optString("message", ""),
                                    date = reqObj.optString("date", ""),
                                    status = reqObj.optString("status", "Open")
                                )
                            )
                        }
                    }
                    list.sortByDescending { it.id }
                }
            } catch (e: Exception) {
                Log.e("CloudSync", "Error fetching requirements: ${e.message}")
            }

            Handler(Looper.getMainLooper()).post {
                callback(list)
            }
        }
    }

    private fun sendHttpGet(urlString: String): String? {
        return try {
            val url = URL(urlString)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            if (conn.responseCode == 200) {
                val reader = BufferedReader(InputStreamReader(conn.inputStream))
                val sb = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    sb.append(line)
                }
                reader.close()
                sb.toString()
            } else {
                Log.e("CloudSync", "GET $urlString failed code: ${conn.responseCode}")
                null
            }
        } catch (e: Exception) {
            Log.e("CloudSync", "GET Exception $urlString: ${e.message}")
            null
        }
    }

    private fun sendHttpPut(urlString: String, jsonBody: String): Boolean {
        return sendHttpRequestWithBody("PUT", urlString, jsonBody)
    }

    private fun sendHttpPatch(urlString: String, jsonBody: String): Boolean {
        return sendHttpRequestWithBody("PATCH", urlString, jsonBody)
    }

    private fun sendHttpRequestWithBody(method: String, urlString: String, jsonBody: String): Boolean {
        return try {
            val url = URL(urlString)
            val conn = url.openConnection() as HttpURLConnection
            
            if (method == "PATCH") {
                conn.requestMethod = "POST"
                conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            } else {
                conn.requestMethod = method
            }

            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Content-Type", "application/json")

            val writer = OutputStreamWriter(conn.outputStream)
            writer.write(jsonBody)
            writer.flush()
            writer.close()

            val respCode = conn.responseCode
            val isSuccess = respCode in 200..299
            Log.d("CloudSync", "HTTP $method $urlString -> Response Code: $respCode (Success: $isSuccess)")
            conn.disconnect()
            isSuccess
        } catch (e: Exception) {
            Log.e("CloudSync", "HTTP Exception $method $urlString: ${e.message}")
            false
        }
    }
}
