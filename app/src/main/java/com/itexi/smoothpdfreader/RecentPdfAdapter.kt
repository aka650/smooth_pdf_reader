package com.itexi.smoothpdfreader

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class RecentPdfAdapter(
    private var pdfList: List<PdfModel>,
    private val onItemClick: (PdfModel) -> Unit,
    private val onMenuClick: (PdfModel, View) -> Unit
) : RecyclerView.Adapter<RecentPdfAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvFileName: TextView = view.findViewById(R.id.tvFileName)
        val tvDetails: TextView = view.findViewById(R.id.tvDetails)
        val ivMenu: ImageView = view.findViewById(R.id.ivMenu)
        val ivIcon: ImageView = view.findViewById(R.id.ivIcon)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recent_pdf, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val pdf = pdfList[position]
        holder.tvFileName.text = pdf.fileName
        holder.tvDetails.text = "${pdf.fileSize} • ${pdf.date}"
        
        // Set icon based on extension
        when (pdf.extension.lowercase()) {
            "pdf" -> holder.ivIcon.setImageResource(R.drawable.ic_app_logo)
            "doc", "docx" -> holder.ivIcon.setImageResource(R.drawable.ic_word)
            "xls", "xlsx" -> holder.ivIcon.setImageResource(R.drawable.ic_excel)
            "ppt", "pptx" -> holder.ivIcon.setImageResource(R.drawable.ic_ppt)
            else -> holder.ivIcon.setImageResource(R.drawable.ic_app_logo)
        }

        holder.itemView.setOnClickListener {
            onItemClick(pdf)
        }

        holder.ivMenu.setOnClickListener {
            onMenuClick(pdf, it)
        }
    }

    fun updateList(newList: List<PdfModel>) {
        this.pdfList = newList
        notifyDataSetChanged()
    }

    override fun getItemCount() = pdfList.size
}
