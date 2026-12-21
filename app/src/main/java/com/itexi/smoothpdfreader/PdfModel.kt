package com.itexi.smoothpdfreader

import android.net.Uri

data class PdfModel(
    val fileName: String,
    val fileSize: String,
    val date: String,
    val uri: Uri,
    val extension: String
)
