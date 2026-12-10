package su.xash.engine.ui

import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import su.xash.engine.databinding.FragmentFilesBinding
import su.xash.engine.util.Prefs
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

class FilesFragment : Fragment() {
    private var _binding: FragmentFilesBinding? = null
    private val binding get() = _binding!!

    private lateinit var currentDir: File
    private var selectedFile: File? = null
    private var clipboardFile: File? = null
    private var isMoveOperation = false
    private var editingFile: File? = null

    private val smartInstallLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { handleSmartAutoInstall(it) }
    }

    private val zipImportLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { extractZipFromUri(it, currentDir) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentFilesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val xashRoot = File(Prefs(requireContext()).gamePath)
        if (!xashRoot.exists()) xashRoot.mkdirs()
        currentDir = xashRoot

        binding.rvFileBrowser.layoutManager = LinearLayoutManager(requireContext())
        loadDirectory(currentDir)

        // أزرار التنقل العلوي
        binding.btnFileBack.setOnClickListener {
            currentDir.parentFile?.let { parent ->
                if (parent.canRead()) loadDirectory(parent)
            }
        }

        binding.btnFileHomeXash.setOnClickListener {
            val root = File(Prefs(requireContext()).gamePath)
            if (!root.exists()) root.mkdirs()
            loadDirectory(root)
        }

        binding.btnFileDownloads.setOnClickListener {
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (downloads.exists() && downloads.canRead()) loadDirectory(downloads)
            else Toast.makeText(requireContext(), "Cannot access Downloads folder", Toast.LENGTH_SHORT).show()
        }

        // الميزة الأيقونية: التثبيت الذكي التلقائي
        binding.btnSmartAutoInstall.setOnClickListener {
            smartInstallLauncher.launch("*/*")
        }

        // استيراد وفك ضغط أرشيف ZIP
        binding.btnImportZipArchive.setOnClickListener {
            zipImportLauncher.launch("application/zip")
        }

        // إنشاء مجلد جديد
        binding.btnCreateNewFolder.setOnClickListener {
            showInputDialog("New Folder", "Enter folder name") { name ->
                val newFolder = File(currentDir, name)
                if (newFolder.mkdirs()) {
                    loadDirectory(currentDir)
                    Toast.makeText(requireContext(), "Folder created!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // لصق الملف المنسوخ أو المنقول
        binding.btnPasteFile.setOnClickListener {
            clipboardFile?.let { src ->
                val dest = File(currentDir, src.name)
                try {
                    src.copyRecursively(dest, overwrite = true)
                    if (isMoveOperation) src.deleteRecursively()
                    clipboardFile = null
                    binding.btnPasteFile.visibility = View.GONE
                    loadDirectory(currentDir)
                    Toast.makeText(requireContext(), "Done!", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Operation failed", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // شريط العمليات السفلي
        binding.btnFileExtract.setOnClickListener {
            selectedFile?.let { file ->
                if (file.extension.equals("zip", ignoreCase = true)) {
                    extractLocalZip(file, currentDir)
                } else {
                    Toast.makeText(requireContext(), "Select a .zip archive to extract", Toast.LENGTH_SHORT).show()
                }
                hideSelectionBar()
            }
        }

        binding.btnFileCopy.setOnClickListener {
            clipboardFile = selectedFile
            isMoveOperation = false
            binding.btnPasteFile.visibility = View.VISIBLE
            hideSelectionBar()
            Toast.makeText(requireContext(), "Copied! Navigate and press PASTE", Toast.LENGTH_SHORT).show()
        }

        binding.btnFileMove.setOnClickListener {
            clipboardFile = selectedFile
            isMoveOperation = true
            binding.btnPasteFile.visibility = View.VISIBLE
            hideSelectionBar()
            Toast.makeText(requireContext(), "Ready to move! Navigate and press PASTE", Toast.LENGTH_SHORT).show()
        }

        binding.btnFileRename.setOnClickListener {
            selectedFile?.let { file ->
                showInputDialog("Rename", file.name) { newName ->
                    val target = File(file.parentFile, newName)
                    if (file.renameTo(target)) loadDirectory(currentDir)
                }
                hideSelectionBar()
            }
        }

        binding.btnFileDelete.setOnClickListener {
            selectedFile?.let { file ->
                AlertDialog.Builder(requireContext())
                    .setTitle("Delete ${file.name}?")
                    .setMessage("Are you sure you want to delete this item?")
                    .setPositiveButton("DELETE") { _, _ ->
                        file.deleteRecursively()
                        loadDirectory(currentDir)
                        hideSelectionBar()
                    }
                    .setNegativeButton("CANCEL", null)
                    .show()
            }
        }

        // محرر النصوص المدمج
        binding.btnSaveEditorFile.setOnClickListener {
            editingFile?.let { file ->
                try {
                    file.writeText(binding.etTextEditorContent.text.toString())
                    Toast.makeText(requireContext(), "Saved ${file.name}!", Toast.LENGTH_SHORT).show()
                    binding.textEditorOverlay.visibility = View.GONE
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Failed to save file", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnCloseEditorFile.setOnClickListener {
            binding.textEditorOverlay.visibility = View.GONE
        }
    }

    private fun loadDirectory(dir: File) {
        currentDir = dir
        binding.tvFileBrowserPath.text = dir.absolutePath
        hideSelectionBar()

        val files = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) ?: emptyList()
        binding.rvFileBrowser.adapter = SimpleFileAdapter(files,
            onClick = { file ->
                if (file.isDirectory) {
                    loadDirectory(file)
                } else {
                    openFileAction(file)
                }
            },
            onLongClick = { file ->
                selectedFile = file
                binding.fileSelectionBar.visibility = View.VISIBLE
                binding.btnFileExtract.visibility = if (file.extension.equals("zip", true)) View.VISIBLE else View.GONE
            }
        )
    }

    private fun openFileAction(file: File) {
        val ext = file.extension.lowercase()
        if (ext in listOf("cfg", "gam", "txt", "ini", "rc", "log")) {
            editingFile = file
            binding.tvEditorFileName.text = "Editing: ${file.name}"
            binding.etTextEditorContent.setText(file.readText())
            binding.textEditorOverlay.visibility = View.VISIBLE
        } else if (ext == "zip") {
            AlertDialog.Builder(requireContext())
                .setTitle(file.name)
                .setMessage("Extract this ZIP archive into the current folder?")
                .setPositiveButton("EXTRACT HERE") { _, _ -> extractLocalZip(file, currentDir) }
                .setNegativeButton("CANCEL", null)
                .show()
        } else {
            Toast.makeText(requireContext(), "File: ${file.name} (${file.length() / 1024} KB)", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleSmartAutoInstall(uri: Uri) {
        try {
            val fileName = getFileNameFromUri(uri) ?: return
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val cstrikeDir = File(Prefs(requireContext()).gamePath, "cstrike")

            val targetSubFolder = when (ext) {
                "bsp", "nav", "txt" -> "maps"
                "mdl" -> "models"
                "wav", "mp3" -> "sound"
                "spr" -> "sprites"
                "wad", "cfg" -> ""
                else -> {
                    if (ext == "zip") {
                        extractZipFromUri(uri, File(Prefs(requireContext()).gamePath))
                        return
                    }
                    ""
                }
            }

            val destDir = if (targetSubFolder.isEmpty()) cstrikeDir else File(cstrikeDir, targetSubFolder)
            if (!destDir.exists()) destDir.mkdirs()

            val destFile = File(destDir, fileName)
            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output -> input.copyTo(output) }
            }
            loadDirectory(currentDir)
            Toast.makeText(requireContext(), "⚡ Installed $fileName into cstrike/$targetSubFolder!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Auto-install failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractZipFromUri(uri: Uri, targetDir: File) {
        try {
            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(targetDir, entry.name)
                        if (entry.isDirectory) outFile.mkdirs()
                        else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            loadDirectory(currentDir)
            Toast.makeText(requireContext(), "Archive extracted successfully!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Extraction failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractLocalZip(zipFile: File, targetDir: File) {
        try {
            ZipInputStream(FileInputStream(zipFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(targetDir, entry.name)
                    if (entry.isDirectory) outFile.mkdirs()
                    else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            loadDirectory(currentDir)
            Toast.makeText(requireContext(), "Extracted ${zipFile.name}!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Extraction failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun getFileNameFromUri(uri: Uri): String? {
        var name: String? = null
        requireContext().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && index >= 0) name = cursor.getString(index)
        }
        return name ?: uri.lastPathSegment
    }

    private fun showInputDialog(title: String, defaultText: String, onConfirm: (String) -> Unit) {
        val input = EditText(requireContext()).apply { setText(defaultText) }
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) onConfirm(text)
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun hideSelectionBar() {
        selectedFile = null
        binding.fileSelectionBar.visibility = View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private class SimpleFileAdapter(
        private val items: List<File>,
        private val onClick: (File) -> Unit,
        private val onLongClick: (File) -> Unit
    ) : RecyclerView.Adapter<SimpleFileAdapter.VH>() {

        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setPadding(24, 22, 24, 22)
                textSize = 13sp
                setTextColor(android.graphics.Color.parseColor("#C7D5E0"))
            }
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val file = items[position]
            val icon = when {
                file.isDirectory -> "📁"
                file.extension.equals("zip", true) -> "📦"
                file.extension.equals("cfg", true) || file.extension.equals("gam", true) -> "📝"
                file.extension.equals("bsp", true) -> "🗺️"
                else -> "📄"
            }
            holder.tv.text = "$icon  ${file.name}"
            holder.tv.setOnClickListener { onClick(file) }
            holder.tv.setOnLongClickListener {
                onLongClick(file)
                true
            }
        }

        override fun getItemCount() = items.size
    }
}
