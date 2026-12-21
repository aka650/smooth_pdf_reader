package com.itexi.smoothpdfreader

import android.content.Intent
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
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MyPdfsActivity : AppCompatActivity() {

    private lateinit var adapter: RecentPdfAdapter
    private var fullList: List<PdfModel> = emptyList()
    private val supportedExtensions = listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_my_pdfs)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        findViewById<ImageView>(R.id.ivBack).setOnClickListener {
            finish()
        }

        setupFilters()
        loadPdfs()
    }

    private fun setupFilters() {
        val chipGroup = findViewById<ChipGroup>(R.id.chipGroupFilters)
        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            
            when (checkedIds.first()) {
                R.id.chipAll -> filterList("ALL")
                R.id.chipPdf -> filterList("pdf")
                R.id.chipWord -> filterList("doc")
                R.id.chipExcel -> filterList("xls")
                R.id.chipPpt -> filterList("ppt")
            }
        }
    }

    private fun filterList(category: String) {
        val filtered = if (category == "ALL") {
            fullList
        } else {
            fullList.filter { it.extension.lowercase().contains(category) }
        }
        
        adapter.updateList(filtered)
        
        val tvEmptyState: TextView = findViewById(R.id.tvEmptyState)
        tvEmptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun loadPdfs() {
        val folder = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        val files = folder?.listFiles { file -> 
            supportedExtensions.contains(file.extension.lowercase())
        }
        
        val rvMyPdfs: RecyclerView = findViewById(R.id.rvMyPdfs)
        val tvEmptyState: TextView = findViewById(R.id.tvEmptyState)

        if (files.isNullOrEmpty()) {
            rvMyPdfs.visibility = View.GONE
            tvEmptyState.visibility = View.VISIBLE
        } else {
            rvMyPdfs.visibility = View.VISIBLE
            tvEmptyState.visibility = View.GONE

            fullList = files.sortedByDescending { it.lastModified() }
                .map { file ->
                    PdfModel(
                        fileName = file.name,
                        fileSize = formatFileSize(file.length()),
                        date = formatDate(file.lastModified()),
                        uri = Uri.fromFile(file),
                        extension = file.extension
                    )
                }

            adapter = RecentPdfAdapter(fullList, { pdf ->
                openPdf(pdf)
            }, { pdf, view ->
                showPdfMenu(pdf, view)
            })

            rvMyPdfs.layoutManager = LinearLayoutManager(this)
            rvMyPdfs.adapter = adapter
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
                    loadPdfs()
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
                        loadPdfs()
                    } else {
                        Toast.makeText(this, "Failed to rename file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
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

    private fun formatFileSize(size: Long): String {
        val kb = size / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1) {
            String.format(Locale.getDefault(), "%.1f MB", mb)
        } else {
            String.format(Locale.getDefault(), "%.1f KB", kb)
        }
    }

    private fun formatDate(timestamp: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }
}
