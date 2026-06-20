package com.escom.p6.ui.filemanager

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.escom.p6.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FileAdapter(
    private val onFileClick: (File) -> Unit
) : ListAdapter<File, FileAdapter.ViewHolder>(FileDiffCallback()) {

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvIcon:    TextView = view.findViewById(R.id.tvFileIcon)
        val tvName:    TextView = view.findViewById(R.id.tvFileName)
        val tvDetails: TextView = view.findViewById(R.id.tvFileDetails)

        init {
            view.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_ID.toInt()) onFileClick(getItem(pos))
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_file, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val file = getItem(position)
        holder.tvIcon.text = if (file.isDirectory) "📁" else getFileIcon(file.extension)
        holder.tvName.text = file.name

        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val date = sdf.format(Date(file.lastModified()))
        val size = if (file.isDirectory) "Carpeta" else formatSize(file.length())
        holder.tvDetails.text = "$size · $date"
    }

    private fun getFileIcon(ext: String): String = when (ext.lowercase()) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp" -> "🖼️"
        "mp4", "avi", "mkv", "mov", "webm"          -> "🎬"
        "mp3", "wav", "ogg", "aac", "flac"          -> "🎵"
        "pdf"                                        -> "📕"
        "doc", "docx"                                -> "📝"
        "xls", "xlsx"                                -> "📊"
        "ppt", "pptx"                                -> "📊"
        "zip", "rar", "7z", "tar", "gz"             -> "🗜️"
        "apk"                                        -> "📦"
        "txt", "md"                                  -> "📄"
        "kt", "java", "py", "js", "html", "xml"     -> "💻"
        else                                         -> "📄"
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024L              -> "$bytes B"
        bytes < 1024L * 1024L     -> "${"%.1f".format(bytes / 1024f)} KB"
        bytes < 1024L * 1024L * 1024L -> "${"%.1f".format(bytes / (1024f * 1024f))} MB"
        else                       -> "${"%.1f".format(bytes / (1024f * 1024f * 1024f))} GB"
    }

    class FileDiffCallback : DiffUtil.ItemCallback<File>() {
        override fun areItemsTheSame(old: File, new: File) = old.absolutePath == new.absolutePath
        override fun areContentsTheSame(old: File, new: File) =
            old.lastModified() == new.lastModified() && old.length() == new.length()
    }
}
