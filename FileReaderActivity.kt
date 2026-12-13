package com.aifilemanager.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class FileReaderActivity : AppCompatActivity() {

    private var pdfRenderer: PdfRenderer? = null
    private var pdfDescriptor: ParcelFileDescriptor? = null
    private var currentPdfPage = 0

    private lateinit var ivReaderImage: ImageView
    private lateinit var tvPdfPage: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_file_reader)

        val path = intent.getStringExtra("file_path") ?: return finish()
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(this, "الملف غير موجود", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        findViewById<Button>(R.id.btnCloseReader).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvReaderTitle).text = file.name

        val scrollText = findViewById<ScrollView>(R.id.scrollText)
        val tvReaderContent = findViewById<TextView>(R.id.tvReaderContent)
        ivReaderImage = findViewById(R.id.ivReaderImage)
        val pdfControls = findViewById<LinearLayout>(R.id.pdfControls)
        tvPdfPage = findViewById(R.id.tvPdfPage)

        val ext = file.extension.lowercase()
        when {
            ext == "pdf" -> {
                ivReaderImage.visibility = View.VISIBLE
                pdfControls.visibility = View.VISIBLE
                openPdf(file)
                findViewById<Button>(R.id.btnPrevPage).setOnClickListener {
                    if (currentPdfPage > 0) showPdfPage(currentPdfPage - 1)
                }
                findViewById<Button>(R.id.btnNextPage).setOnClickListener {
                    val count = pdfRenderer?.pageCount ?: 0
                    if (currentPdfPage + 1 < count) showPdfPage(currentPdfPage + 1)
                }
            }
            ext in setOf("jpg", "jpeg", "png", "webp", "bmp", "gif") -> {
                ivReaderImage.visibility = View.VISIBLE
                val bmp = BitmapFactory.decodeFile(file.absolutePath)
                ivReaderImage.setImageBitmap(bmp)
            }
            else -> {
                scrollText.visibility = View.VISIBLE
                try {
                    val text = if (file.length() > 512_000) {
                        file.inputStream().bufferedReader().use {
                            val buf = CharArray(100_000)
                            val read = it.read(buf)
                            String(buf, 0, maxOf(0, read)) + "\n\n... (تم عرض أول جزء لكبر حجم الملف)"
                        }
                    } else {
                        file.readText()
                    }
                    tvReaderContent.text = text.ifBlank { "(ملف فارغ)" }
                } catch (e: Exception) {
                    tvReaderContent.text = "لا يمكن قراءة هذا النوع من الملفات كنص."
                }
            }
        }
    }

    private fun openPdf(file: File) {
        try {
            pdfDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            pdfRenderer = PdfRenderer(pdfDescriptor!!)
            if ((pdfRenderer?.pageCount ?: 0) > 0) {
                showPdfPage(0)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "تعذّر فتح ملف PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showPdfPage(index: Int) {
        val renderer = pdfRenderer ?: return
        currentPdfPage = index
        val page = renderer.openPage(index)
        val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        page.close()
        ivReaderImage.setImageBitmap(bmp)
        tvPdfPage.text = "${index + 1} / ${renderer.pageCount}"
    }

    override fun onDestroy() {
        try { pdfRenderer?.close() } catch (_: Exception) {}
        try { pdfDescriptor?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
