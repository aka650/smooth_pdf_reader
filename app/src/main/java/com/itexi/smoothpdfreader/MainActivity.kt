package com.itexi.smoothpdfreader

import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.util.Log
import android.widget.FrameLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_BASE
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Calendar

class MainActivity : AppCompatActivity() {

    private val editQueue = mutableListOf<Uri>()
    private val editedUris = mutableListOf<Uri>()

    private var totalInQueue = 0

    private var mInterstitialAd: InterstitialAd? = null
    private val liveInterstitialAdUnitId = "ca-app-pub-7198811707841035/1773594086"
    private val testInterstitialAdUnitId = "ca-app-pub-3940256099942544/1033173712"

    private val imageEditLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val editedUriString = result.data?.getStringExtra("edited_uri")
                val skipRemaining = result.data?.getBooleanExtra("skip_remaining", false) ?: false

                if (editedUriString != null) {
                    editedUris.add(Uri.parse(editedUriString))
                }

                if (skipRemaining) {
                    // User tapped "SAVE ALL" - include all remaining images directly and generate PDF
                    editedUris.addAll(editQueue)
                    editQueue.clear()
                    createPdfFromImages(editedUris)
                    editedUris.clear()
                } else {
                    processNextInQueue()
                }
            } else {
                // If cancelled, just move to next
                processNextInQueue()
            }
        }

    private fun processNextInQueue() {
        if (editQueue.isNotEmpty()) {
            val currentIndex = totalInQueue - editQueue.size + 1
            val uri = editQueue.removeAt(0)
            val intent = Intent(this, ImageEditActivity::class.java)
            intent.putExtra("image_uri", uri.toString())
            intent.putExtra("current_index", currentIndex)
            intent.putExtra("total_count", totalInQueue)
            imageEditLauncher.launch(intent)
        } else if (editedUris.isNotEmpty()) {
            // All edited, create PDF
            createPdfFromImages(editedUris)
            editedUris.clear()
        }
    }

    private val pickMultipleImagesLauncher =
        registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            if (uris.isNotEmpty()) {
                val isEnhanceOn = getSharedPreferences("AppPrefs", MODE_PRIVATE)
                    .getBoolean("magic_enhance", false)

                if (isEnhanceOn) {
                    editedUris.clear()
                    editQueue.clear()
                    editQueue.addAll(uris)
                    totalInQueue = uris.size
                    processNextInQueue()
                } else {
                    createPdfFromImages(uris)
                }
            }
        }

    private val pickPdfLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            uri?.let { convertPdfToImages(it) }
        }

    private val scannerLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val scanningResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)

                // Save the PDF immediately.
                // If "Manual Edit Mode" was ON, the user already applied filters inside the Scanner UI.
                scanningResult?.pdf?.let { pdf ->
                    saveScannedPdf(pdf.uri)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // Adjust padding for system bars
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // Apply top padding for status bar so Banner Ad sits cleanly at the top
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0)
            insets
        }

        setupQuickActions()
        setupRecentPdfs()
        setupBottomNav()
        updateGreeting()
        setupEnhanceToggle()
        setupBannerAd()
        loadInterstitialAd(showOnLoad = true)

        findViewById<View>(R.id.tvSeeAll).setOnClickListener {
            startActivity(Intent(this, MyPdfsActivity::class.java))
        }

        findViewById<View>(R.id.fabCamera).setOnClickListener {
            startScanning()
        }

        // Bonus: Make the banner clickable
        findViewById<View>(R.id.tvBannerTitle).parent.let { banner ->
            (banner as View).setOnClickListener {
                startScanning()
            }
        }

        checkNetworkStatus()
    }

    private var noNetworkDialog: Dialog? = null

    override fun onResume() {
        super.onResume()
        checkNetworkStatus()
        CloudSyncManager.startOrUpdateSession(this)
    }

    private fun checkNetworkStatus() {
        if (!NetworkUtils.isNetworkAvailable(this)) {
            showNoNetworkDialog()
        } else {
            noNetworkDialog?.dismiss()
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
                setupBannerAd()
            } else {
                Toast.makeText(this, R.string.network_required_title, Toast.LENGTH_SHORT).show()
            }
        }
        noNetworkDialog = dialog
        dialog.show()
    }

    override fun onDestroy() {
        super.onDestroy()
        noNetworkDialog?.dismiss()
    }

    private fun setupEnhanceToggle() {
        val switch: SwitchMaterial = findViewById(R.id.switchMagicEnhance)
        val prefs = getSharedPreferences("AppPrefs", MODE_PRIVATE)

        switch.isChecked = prefs.getBoolean("magic_enhance", false)
        switch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("magic_enhance", isChecked).apply()
        }
    }

    private fun setupBannerAd(unitId: String = "ca-app-pub-7198811707841035/1816155210") {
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
                Log.e("AdMob", "Banner ad ($unitId) failed to load: ${adError.message} (Code: ${adError.code})")
                // If live ad fails (e.g. Code 3 No Fill for new ad unit), fallback to test ad for debug testing
                if (unitId != "ca-app-pub-3940256099942544/6300978111") {
                    Log.d("AdMob", "Fallback: Loading Test Banner Ad Unit ID...")
                    setupBannerAd("ca-app-pub-3940256099942544/6300978111")
                }
            }
            override fun onAdLoaded() {
                Log.d("AdMob", "Banner ad ($unitId) loaded successfully!")
            }
        }

        val adRequest = AdRequest.Builder().build()
        adView.loadAd(adRequest)
    }

    private fun loadInterstitialAd(showOnLoad: Boolean = false, unitId: String = liveInterstitialAdUnitId) {
        val adRequest = AdRequest.Builder().build()
        InterstitialAd.load(
            this,
            unitId,
            adRequest,
            object : InterstitialAdLoadCallback() {
                override fun onAdFailedToLoad(adError: LoadAdError) {
                    Log.e("AdMob", "Interstitial ad failed to load: ${adError.message} (Code: ${adError.code})")
                    mInterstitialAd = null
                    if (unitId != testInterstitialAdUnitId) {
                        Log.d("AdMob", "Fallback: Loading Test Interstitial Ad Unit ID...")
                        loadInterstitialAd(showOnLoad, testInterstitialAdUnitId)
                    }
                }

                override fun onAdLoaded(interstitialAd: InterstitialAd) {
                    Log.d("AdMob", "Interstitial ad loaded successfully!")
                    mInterstitialAd = interstitialAd
                    if (showOnLoad) {
                        showInterstitialAd()
                    }
                }
            }
        )
    }

    private fun showInterstitialAd() {
        if (mInterstitialAd != null) {
            mInterstitialAd?.show(this)
            mInterstitialAd = null
            // Preload next interstitial ad
            loadInterstitialAd(showOnLoad = false)
        } else {
            Log.d("AdMob", "Interstitial ad was not ready yet.")
            loadInterstitialAd(showOnLoad = false)
        }
    }

    private fun updateGreeting() {
        val greetingText = findViewById<TextView>(R.id.tvGreeting)
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)

        val greeting = when (hour) {
            in 5..11 -> getString(R.string.good_morning)
            in 12..16 -> getString(R.string.good_afternoon)
            else -> getString(R.string.good_evening)
        }
        greetingText.text = greeting
    }

    private fun startScanning() {
        val isEnhanceOn = getSharedPreferences("AppPrefs", MODE_PRIVATE)
            .getBoolean("magic_enhance", false)

        // Use FULL mode if toggle is ON to show filters at the bottom immediately.
        // Note: FULL mode auto-applies "Magic" filters to remove shadows.
        // If you want a 100% normal page, keep the "Manual Edit Mode" toggle OFF.
        val mode = if (isEnhanceOn) SCANNER_MODE_FULL else SCANNER_MODE_BASE

        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(mode)
            .setResultFormats(RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF)
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .build()

        val scanner = GmsDocumentScanning.getClient(options)

        scanner.getStartScanIntent(this)
            .addOnSuccessListener { intentSender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun convertPdfToImages(pdfUri: Uri) {
        try {
            val pfd = contentResolver.openFileDescriptor(pdfUri, "r") ?: return
            val renderer = android.graphics.pdf.PdfRenderer(pfd)
            val pageCount = renderer.pageCount

            for (i in 0 until pageCount) {
                val page = renderer.openPage(i)
                val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                saveBitmapAsImage(bitmap, "PDF_Page_${i + 1}_${System.currentTimeMillis()}.jpg")

                page.close()
            }

            renderer.close()
            pfd.close()

            Toast.makeText(this, "Extracted $pageCount images to Pictures", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Conversion failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveBitmapAsImage(bitmap: Bitmap, fileName: String) {
        val destFile = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), fileName)
        FileOutputStream(destFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
        }
    }

    private fun shareApp() {
        val shareIntent = Intent(Intent.ACTION_SEND)
        shareIntent.type = "text/plain"
        val shareMessage = "Check out this amazing Photo to PDF Scanner app! \n\nhttps://play.google.com/store/apps/details?id=${packageName}"
        shareIntent.putExtra(Intent.EXTRA_TEXT, shareMessage)
        startActivity(Intent.createChooser(shareIntent, "Share app via"))
    }

    private fun createPdfFromImages(uris: List<Uri>) {
        val pdfDocument = PdfDocument()

        try {
            uris.forEachIndexed { index, uri ->
                val options = BitmapFactory.Options()
                options.inJustDecodeBounds = true
                contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }

                // Scale down if image is too large (Target height ~1500px for PDF)
                options.inSampleSize = calculateInSampleSize(options, 1000, 1500)
                options.inJustDecodeBounds = false

                val bitmap = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }

                if (bitmap != null) {
                    val pageInfo = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, index + 1).create()
                    val page = pdfDocument.startPage(pageInfo)

                    page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                    pdfDocument.finishPage(page)

                    // CRITICAL: Free memory immediately
                    bitmap.recycle()
                }
            }

            val fileName = "Gallery_Scan_${System.currentTimeMillis()}.pdf"
            val file = File(getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), fileName)
            FileOutputStream(file).use { pdfDocument.writeTo(it) }

            Toast.makeText(this, "PDF created: $fileName", Toast.LENGTH_LONG).show()
            setupRecentPdfs()
            CloudSyncManager.logScanEvent(this, "GALLERY_TO_PDF")
            showInterstitialAd()
        } catch (e: IOException) {
            e.printStackTrace()
            Toast.makeText(this, "Failed to create PDF", Toast.LENGTH_SHORT).show()
        } finally {
            pdfDocument.close()
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height: Int, width: Int) = options.outHeight to options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight: Int = height / 2
            val halfWidth: Int = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun saveScannedPdf(tempUri: Uri) {
        try {
            val fileName = "Scanned_${System.currentTimeMillis()}.pdf"
            val destFile = File(getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), fileName)

            contentResolver.openInputStream(tempUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }

            Toast.makeText(this, "PDF Saved: $fileName", Toast.LENGTH_LONG).show()
            setupRecentPdfs() // Refresh list
            CloudSyncManager.logScanEvent(this, "DOCUMENT_SCAN")
            showInterstitialAd()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Failed to save PDF", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openPdf(pdf: PdfModel) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            val contentUri = FileProvider.getUriForFile(this, "${packageName}.provider", File(pdf.uri.path!!))
            intent.setDataAndType(contentUri, getMimeType(pdf.extension))
            intent.flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            startActivity(Intent.createChooser(intent, "Open File with"))
        } catch (e: Exception) {
            Toast.makeText(this, "No suitable app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getMimeType(extension: String): String {
        return when (extension.lowercase()) {
            "pdf" -> "application/pdf"
            "doc", "docx" -> "application/msword"
            "xls", "xlsx" -> "application/vnd.ms-excel"
            "ppt", "pptx" -> "application/vnd.ms-powerpoint"
            else -> "*/*"
        }
    }

    private fun showPdfMenu(pdf: PdfModel, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.menu_pdf_item, popup.menu)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_share -> {
                    sharePdf(pdf)
                    true
                }
                R.id.action_edit -> {
                    renamePdf(pdf)
                    true
                }
                R.id.action_delete -> {
                    deletePdf(pdf)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun sharePdf(pdf: PdfModel) {
        try {
            val contentUri = FileProvider.getUriForFile(this, "${packageName}.provider", File(pdf.uri.path!!))
            val shareIntent = Intent(Intent.ACTION_SEND)
            shareIntent.type = getMimeType(pdf.extension)
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri)
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(shareIntent, "Share File via"))
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to share file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun deletePdf(pdf: PdfModel) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_pdf_title)
            .setMessage(R.string.delete_pdf_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                val file = File(pdf.uri.path!!)
                if (file.exists() && file.delete()) {
                    Toast.makeText(this, "File deleted", Toast.LENGTH_SHORT).show()
                    setupRecentPdfs()
                } else {
                    Toast.makeText(this, "Failed to delete file", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun renamePdf(pdf: PdfModel) {
        val input = EditText(this)
        input.setText(pdf.fileName.substringBeforeLast("."))
        input.setSelectAllOnFocus(true)

        val container = LinearLayout(this)
        container.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(60, 20, 60, 0)
        input.layoutParams = lp
        container.addView(input)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rename_pdf)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.rename) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    val finalName = "$newName.${pdf.extension}"
                    val oldFile = File(pdf.uri.path!!)
                    val newFile = File(oldFile.parent, finalName)

                    if (oldFile.renameTo(newFile)) {
                        Toast.makeText(this, "File Renamed", Toast.LENGTH_SHORT).show()
                        setupRecentPdfs()
                    } else {
                        Toast.makeText(this, "Failed to rename file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    private fun setupBottomNav() {
        findViewById<View>(R.id.navMyPdfs).setOnClickListener {
            startActivity(Intent(this, MyPdfsActivity::class.java))
        }
        findViewById<View>(R.id.navSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun setupQuickActions() {
        // Customize Quick Action buttons (Icons and Text)

        // Scan Document (Default in layout)
        configureAction(findViewById(R.id.actionScan),
            R.string.action_scan, android.R.drawable.ic_menu_camera, R.color.icon_bg_scan)

        // Gallery to PDF
        configureAction(findViewById(R.id.actionGallery),
            R.string.action_gallery, android.R.drawable.ic_menu_gallery, R.color.icon_bg_gallery)

        // My PDFs
        configureAction(findViewById(R.id.actionMyPdfs),
            R.string.action_mypdfs, android.R.drawable.ic_menu_save, R.color.icon_bg_mypdfs)

        // Share App
        configureAction(findViewById(R.id.actionShare),
            R.string.action_share, android.R.drawable.ic_menu_share, R.color.icon_bg_share)

        // PDF to Image
        configureAction(findViewById(R.id.actionPhotoScanner),
            R.string.action_pdf_to_image, android.R.drawable.ic_menu_gallery, R.color.icon_bg_photo_scanner)

        // Settings
        configureAction(findViewById(R.id.actionSettings),
            R.string.action_settings, android.R.drawable.ic_menu_preferences, R.color.icon_bg_settings)
    }

    private fun configureAction(view: View, textRes: Int, iconRes: Int, colorRes: Int) {
        val title = getString(textRes).replace("\n", " ")
        view.findViewById<TextView>(R.id.tvActionName).setText(textRes)
        val icon = view.findViewById<ImageView>(R.id.ivActionIcon)
        icon.setImageResource(iconRes)
        icon.backgroundTintList = ContextCompat.getColorStateList(this, colorRes)

        view.setOnClickListener {
            when (textRes) {
                R.string.action_scan -> startScanning()
                R.string.action_gallery -> {
                    pickMultipleImagesLauncher.launch("image/*")
                }
                R.string.action_mypdfs -> {
                    startActivity(Intent(this, MyPdfsActivity::class.java))
                }
                R.string.action_share -> {
                    shareApp()
                }
                R.string.action_pdf_to_image -> {
                    pickPdfLauncher.launch("application/pdf")
                }
                R.string.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
                else -> Toast.makeText(this, "Opening $title", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupRecentPdfs() {
        val rvRecent: RecyclerView = findViewById(R.id.rvRecent)
        rvRecent.layoutManager = LinearLayoutManager(this)

        val pdfFolder = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        val supportedExtensions = listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx")
        val files = pdfFolder?.listFiles { file ->
            supportedExtensions.contains(file.extension.lowercase())
        }

        if (files.isNullOrEmpty()) {
            // No real files yet
            rvRecent.adapter = RecentPdfAdapter(emptyList(), {}, { _, _ -> })
        } else {
            val pdfList = files.sortedByDescending { it.lastModified() }
                .take(3)
                .map { file ->
                    PdfModel(
                        fileName = file.name,
                        fileSize = formatFileSize(file.length()),
                        date = formatDate(file.lastModified()),
                        uri = Uri.fromFile(file),
                        extension = file.extension
                    )
                }

            rvRecent.adapter = RecentPdfAdapter(pdfList, { pdf ->
                openPdf(pdf)
            }, { pdf, view ->
                showPdfMenu(pdf, view)
            })
        }
        rvRecent.isNestedScrollingEnabled = false
    }

    private fun formatFileSize(size: Long): String {
        val kb = size / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1) {
            String.format(java.util.Locale.getDefault(), "%.1f MB", mb)
        } else {
            String.format(java.util.Locale.getDefault(), "%.1f KB", kb)
        }
    }

    private fun formatDate(timestamp: Long): String {
        val sdf = java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault())
        return sdf.format(java.util.Date(timestamp))
    }
}
