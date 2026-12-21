package com.itexi.smoothpdfreader

import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.io.FileOutputStream

class ImageEditActivity : AppCompatActivity() {

    private lateinit var originalBitmap: Bitmap
    private var currentBitmap: Bitmap? = null
    private lateinit var ivPreview: ImageView
    private var imageUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_image_edit)

        ivPreview = findViewById(R.id.ivPreview)
        val imageUriString = intent.getStringExtra("image_uri")
        val currentIndex = intent.getIntExtra("current_index", 1)
        val totalCount = intent.getIntExtra("total_count", 1)
        
        if (imageUriString == null) {
            finish()
            return
        }
        imageUri = Uri.parse(imageUriString)

        // Update UI with progress and dynamic button text
        findViewById<TextView>(R.id.tvPageProgress).text = "$currentIndex / $totalCount"
        val btnDone = findViewById<TextView>(R.id.tvDone)
        btnDone.text = if (currentIndex < totalCount) "NEXT" else "SAVE PDF"

        val tvSaveAll = findViewById<TextView>(R.id.tvSaveAll)
        if (totalCount > 1 && currentIndex < totalCount) {
            tvSaveAll.visibility = View.VISIBLE
            tvSaveAll.setOnClickListener { saveAndFinish(skipRemaining = true) }
        } else {
            tvSaveAll.visibility = View.GONE
        }

        try {
            originalBitmap = BitmapFactory.decodeStream(contentResolver.openInputStream(imageUri!!))
            currentBitmap = originalBitmap
            ivPreview.setImageBitmap(currentBitmap)
        } catch (e: Exception) {
            e.printStackTrace()
            finish()
            return
        }

        findViewById<View>(R.id.ivBack).setOnClickListener { finish() }
        findViewById<View>(R.id.tvDone).setOnClickListener { saveAndFinish(skipRemaining = false) }
        findViewById<View>(R.id.btnRotate).setOnClickListener { rotateImage() }
        findViewById<View>(R.id.btnCrop).setOnClickListener { enterCropMode() }

        findViewById<View>(R.id.btnCancelCrop).setOnClickListener { exitCropMode() }
        findViewById<View>(R.id.btnApplyCrop).setOnClickListener { applyCrop() }

        setupFilters()
    }

    private fun enterCropMode() {
        if (currentBitmap == null) return
        val cropOverlay: CropOverlayView = findViewById(R.id.cropOverlayView)
        val clCropToolbar: View = findViewById(R.id.clCropToolbar)
        val hsvFilters: View = findViewById(R.id.hsvFilters)
        val llTools: View = findViewById(R.id.llTools)

        cropOverlay.visibility = View.VISIBLE
        clCropToolbar.visibility = View.VISIBLE
        hsvFilters.visibility = View.GONE
        llTools.visibility = View.GONE

        cropOverlay.initForBitmap(currentBitmap!!, ivPreview)
    }

    private fun exitCropMode() {
        val cropOverlay: CropOverlayView = findViewById(R.id.cropOverlayView)
        val clCropToolbar: View = findViewById(R.id.clCropToolbar)
        val hsvFilters: View = findViewById(R.id.hsvFilters)
        val llTools: View = findViewById(R.id.llTools)

        cropOverlay.visibility = View.GONE
        clCropToolbar.visibility = View.GONE
        hsvFilters.visibility = View.VISIBLE
        llTools.visibility = View.VISIBLE
    }

    private fun applyCrop() {
        val cropOverlay: CropOverlayView = findViewById(R.id.cropOverlayView)
        val cropped = cropOverlay.getCroppedBitmap(currentBitmap!!, ivPreview)
        if (cropped != null) {
            currentBitmap = cropped
            originalBitmap = cropped
            ivPreview.setImageBitmap(currentBitmap)
            setupFilters()
            android.widget.Toast.makeText(this, "Crop applied!", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            android.widget.Toast.makeText(this, "Failed to crop image", android.widget.Toast.LENGTH_SHORT).show()
        }
        exitCropMode()
    }

    private fun rotateImage() {
        val matrix = Matrix()
        matrix.postRotate(90f)
        currentBitmap = Bitmap.createBitmap(currentBitmap!!, 0, 0, currentBitmap!!.width, currentBitmap!!.height, matrix, true)
        ivPreview.setImageBitmap(currentBitmap)
    }

    private fun setupFilters() {
        val filterList = findViewById<LinearLayout>(R.id.llFilters)
        val filters = listOf(
            Filter("Original", ColorMatrix()),
            Filter("Magic", getMagicMatrix()),
            Filter("Bright", getBrightMatrix()),
            Filter("Gray", getGrayMatrix()),
            Filter("B&W", getBWMatrix())
        )

        filters.forEach { filter ->
            val view = LayoutInflater.from(this).inflate(R.layout.item_filter, filterList, false)
            view.findViewById<TextView>(R.id.tvFilterName).text = filter.name
            
            // Generate a small preview for the filter icon
            val smallBitmap = Bitmap.createScaledBitmap(originalBitmap, 100, 100, false)
            view.findViewById<ImageView>(R.id.ivFilterPreview).setImageBitmap(applyFilter(smallBitmap, filter.matrix))
            
            view.setOnClickListener {
                currentBitmap = applyFilter(originalBitmap, filter.matrix)
                ivPreview.setImageBitmap(currentBitmap)
            }
            filterList.addView(view)
        }
    }

    private fun applyFilter(bitmap: Bitmap, matrix: ColorMatrix): Bitmap {
        val config = bitmap.config ?: Bitmap.Config.ARGB_8888
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, config)
        val canvas = Canvas(out)
        val paint = Paint()
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return out
    }

    private fun getMagicMatrix(): ColorMatrix {
        val matrix = ColorMatrix()
        matrix.setSaturation(1.2f) // Boost color
        val contrast = 1.4f
        val translate = (-.5f * contrast + .5f) * 255f
        val contrastMatrix = ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        ))
        matrix.postConcat(contrastMatrix)
        return matrix
    }

    private fun getBrightMatrix(): ColorMatrix {
        val matrix = ColorMatrix()
        val brightness = 40f
        matrix.set(floatArrayOf(
            1f, 0f, 0f, 0f, brightness,
            0f, 1f, 0f, 0f, brightness,
            0f, 0f, 1f, 0f, brightness,
            0f, 0f, 0f, 1f, 0f
        ))
        return matrix
    }

    private fun getGrayMatrix(): ColorMatrix {
        val matrix = ColorMatrix()
        matrix.setSaturation(0f)
        return matrix
    }

    private fun getBWMatrix(): ColorMatrix {
        val matrix = ColorMatrix()
        matrix.setSaturation(0f)
        val contrast = 2.0f
        val translate = (-.5f * contrast + .5f) * 255f
        val contrastMatrix = ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        ))
        matrix.postConcat(contrastMatrix)
        return matrix
    }

    private fun saveAndFinish(skipRemaining: Boolean = false) {
        try {
            val file = File(cacheDir, "edited_image_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                currentBitmap?.compress(Bitmap.CompressFormat.JPEG, 100, out)
            }
            intent.putExtra("edited_uri", Uri.fromFile(file).toString())
            intent.putExtra("skip_remaining", skipRemaining)
            setResult(RESULT_OK, intent)
            finish()
        } catch (e: Exception) {
            e.printStackTrace()
            finish()
        }
    }

    data class Filter(val name: String, val matrix: ColorMatrix)
}
