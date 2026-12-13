package com.aifilemanager.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

class MainActivity : AppCompatActivity() {

    private val prefsName = "ai_file_manager_prefs"
    private val keyGemini = "gemini_api_key"

    private var currentDir: File = Environment.getExternalStorageDirectory()
    private var allItems: List<File> = emptyList()
    private var filteredItems: List<File> = emptyList()

    private lateinit var tvCurrentPath: TextView
    private lateinit var permissionBanner: LinearLayout
    private lateinit var etSearch: EditText
    private lateinit var rvFiles: RecyclerView
    private lateinit var adapter: FileAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvCurrentPath = findViewById(R.id.tvCurrentPath)
        permissionBanner = findViewById(R.id.permissionBanner)
        etSearch = findViewById(R.id.etSearch)
        rvFiles = findViewById(R.id.rvFiles)

        adapter = FileAdapter(
            onClick = { file ->
                if (file.isDirectory) {
                    loadDirectory(file)
                } else {
                    val intent = Intent(this, FileReaderActivity::class.java)
                    intent.putExtra("file_path", file.absolutePath)
                    startActivity(intent)
                }
            },
            onMoreClick = { file -> showFileActionsDialog(file) }
        )

        rvFiles.layoutManager = LinearLayoutManager(this)
        rvFiles.adapter = adapter

        findViewById<Button>(R.id.btnGrantPermission).setOnClickListener { requestStoragePermission() }
        findViewById<Button>(R.id.btnBackFolder).setOnClickListener {
            val parent = currentDir.parentFile
            if (parent != null && parent.canRead()) {
                loadDirectory(parent)
            }
        }
        findViewById<Button>(R.id.btnNewFolder).setOnClickListener { showCreateFolderDialog() }
        findViewById<Button>(R.id.btnAiSettings).setOnClickListener { showApiKeyDialog() }
        findViewById<Button>(R.id.btnAiOrganize).setOnClickListener { runAiOrganization() }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applySearch(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        if (hasStoragePermission()) {
            permissionBanner.visibility = View.GONE
            loadDirectory(currentDir)
        } else {
            permissionBanner.visibility = View.VISIBLE
        }
    }

    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                101
            )
        }
    }

    private fun loadDirectory(dir: File) {
        currentDir = dir
        tvCurrentPath.text = dir.absolutePath
        val list = dir.listFiles()?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })) ?: emptyList()
        allItems = list
        applySearch(etSearch.text.toString())
    }

    private fun applySearch(query: String) {
        val q = query.trim().lowercase()
        filteredItems = if (q.isEmpty()) allItems else allItems.filter { it.name.lowercase().contains(q) }
        adapter.submit(filteredItems)
    }

    private fun showCreateFolderDialog() {
        val input = EditText(this).apply { hint = "اسم المجلد الجديد" }
        AlertDialog.Builder(this)
            .setTitle("إنشاء مجلد جديد")
            .setView(input)
            .setPositiveButton("إنشاء") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    val f = File(currentDir, name)
                    if (f.mkdir()) loadDirectory(currentDir)
                    else Toast.makeText(this, "تعذّر إنشاء المجلد", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showFileActionsDialog(file: File) {
        val options = arrayOf("إعادة تسمية", "حذف نهائي")
        AlertDialog.Builder(this)
            .setTitle(file.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showRenameDialog(file)
                    1 -> showDeleteConfirmDialog(file)
                }
            }
            .show()
    }

    private fun showRenameDialog(file: File) {
        val input = EditText(this).apply { setText(file.name) }
        AlertDialog.Builder(this)
            .setTitle("إعادة التسمية")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty() && newName != file.name) {
                    val dest = File(file.parentFile, newName)
                    if (file.renameTo(dest)) {
                        loadDirectory(currentDir)
                        Toast.makeText(this, "تم تغيير الاسم ✓", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "تعذّر تغيير الاسم", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showDeleteConfirmDialog(file: File) {
        AlertDialog.Builder(this)
            .setTitle("تأكيد الحذف")
            .setMessage("هل أنت متأكد من حذف «${file.name}»؟")
            .setPositiveButton("حذف") { _, _ ->
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (ok) {
                    loadDirectory(currentDir)
                    Toast.makeText(this, "تم الحذف ✓", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "تعذّر الحذف", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showApiKeyDialog() {
        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        val input = EditText(this).apply {
            hint = "AIzaSy..."
            setText(prefs.getString(keyGemini, "") ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle("مفتاح Gemini AI المجاني")
            .setMessage("احصل على مفتاح مجاني من Google AI Studio والصقه هنا:")
            .setView(input)
            .setPositiveButton("حفظ") { _, _ ->
                prefs.edit().putString(keyGemini, input.text.toString().trim()).apply()
                Toast.makeText(this, "تم حفظ المفتاح ✓", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun runAiOrganization() {
        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        val apiKey = prefs.getString(keyGemini, "")?.trim() ?: ""
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "أدخل مفتاح Gemini AI أولاً", Toast.LENGTH_SHORT).show()
            showApiKeyDialog()
            return
        }
        if (allItems.isEmpty()) {
            Toast.makeText(this, "المجلد فارغ", Toast.LENGTH_SHORT).show()
            return
        }

        val loading = AlertDialog.Builder(this)
            .setTitle("جاري التحليل...")
            .setMessage("يقوم الذكاء الاصطناعي بقراءة الملفات واقتراح خطة التنظيم...")
            .setCancelable(false)
            .show()

        Thread {
            try {
                val proposals = GeminiHelper.proposeFolderOrganization(apiKey, allItems)
                runOnUiThread {
                    loading.dismiss()
                    if (proposals.isEmpty()) {
                        Toast.makeText(this, "لم يقترح الذكاء الاصطناعي أي تعديلات لهذا المجلد.", Toast.LENGTH_LONG).show()
                    } else {
                        showApprovalDialog(proposals)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loading.dismiss()
                    AlertDialog.Builder(this)
                        .setTitle("تعذّر الاتصال")
                        .setMessage("تأكد من الإنترنت وصحة المفتاح.\n${e.message}")
                        .setPositiveButton("حسناً", null)
                        .show()
                }
            }
        }.start()
    }

    private fun showApprovalDialog(proposals: List<AiActionProposal>) {
        val labels = proposals.map { p ->
            when (p.action) {
                "rename" -> "✏️ إعادة تسمية: ${p.fileName} ⬅️ ${p.newNameOrFolder}\n(${p.reason})"
                "move" -> "📁 نقل: ${p.fileName} ⬅️ مجلد ${p.newNameOrFolder}\n(${p.reason})"
                "delete" -> "🗑️ حذف مقترح: ${p.fileName}\n(${p.reason})"
                else -> p.fileName
            }
        }.toTypedArray()

        val checked = BooleanArray(proposals.size) { i -> proposals[i].approved }

        AlertDialog.Builder(this)
            .setTitle("خطة التنظيم المقترحة (اختر ما توافق عليه)")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                proposals[which].approved = isChecked
            }
            .setPositiveButton("موافق وتنفيذ المحدد") { _, _ ->
                executeApprovedProposals(proposals.filter { it.approved })
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun executeApprovedProposals(approvedList: List<AiActionProposal>) {
        var successCount = 0
        for (p in approvedList) {
            val src = File(currentDir, p.fileName)
            if (!src.exists()) continue
            when (p.action) {
                "rename" -> {
                    val dst = File(currentDir, p.newNameOrFolder)
                    if (!dst.exists() && src.renameTo(dst)) successCount++
                }
                "move" -> {
                    val folder = File(currentDir, p.newNameOrFolder)
                    if (!folder.exists()) folder.mkdirs()
                    val dst = File(folder, src.name)
                    if (!dst.exists() && src.renameTo(dst)) successCount++
                }
                "delete" -> {
                    val ok = if (src.isDirectory) src.deleteRecursively() else src.delete()
                    if (ok) successCount++
                }
            }
        }
        loadDirectory(currentDir)
        Toast.makeText(this, "تم تنفيذ $successCount إجراء بنجاح ✓", Toast.LENGTH_LONG).show()
    }
}

class FileAdapter(
    private val onClick: (File) -> Unit,
    private val onMoreClick: (File) -> Unit
) : RecyclerView.Adapter<FileAdapter.VH>() {

    private var items: List<File> = emptyList()

    fun submit(newItems: List<File>) {
        items = newItems
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: TextView = v.findViewById(R.id.tvFileIcon)
        val name: TextView = v.findViewById(R.id.tvFileName)
        val meta: TextView = v.findViewById(R.id.tvFileMeta)
        val more: Button = v.findViewById(R.id.btnFileMore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_file, parent, false)
        return VH(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val file = items[position]
        holder.icon.text = when {
            file.isDirectory -> "📁"
            file.extension.lowercase() == "pdf" -> "📕"
            file.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp") -> "🖼️"
            else -> "📄"
        }
        holder.name.text = file.name
        holder.meta.text = if (file.isDirectory) {
            "مجلد"
        } else {
            val kb = maxOf(1L, file.length() / 1024)
            "$kb KB"
        }
        holder.itemView.setOnClickListener { onClick(file) }
        holder.more.setOnClickListener { onMoreClick(file) }
    }
}
