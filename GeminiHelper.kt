package com.aifilemanager.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AiActionProposal(
    val action: String,      // "rename", "move", "delete"
    val fileName: String,
    val newNameOrFolder: String,
    val reason: String,
    var approved: Boolean
)

object GeminiHelper {

    fun proposeFolderOrganization(apiKey: String, files: List<File>): List<AiActionProposal> {
        val fileDescriptions = files.take(60).joinToString("\n") { file ->
            val type = if (file.isDirectory) "مجلد" else "ملف (${file.length() / 1024} KB)"
            var snippet = ""
            if (!file.isDirectory && isReadableText(file) && file.length() < 64_000) {
                try {
                    val text = file.readText().replace("\s+".toRegex(), " ").take(180)
                    if (text.isNotBlank()) snippet = " | مقتطف: $text"
                } catch (_: Exception) {}
            }
            "- ${file.name} [$type]$snippet"
        }

        val prompt = """
            أنت مساعد ذكي لتنظيم الملفات في جهاز أندرويد.
            هذه قائمة الملفات والمجلدات الموجودة حالياً:
            $fileDescriptions

            اقترح خطة عملية لتنظيمها بـ 3 أنواع أوامر فقط:
            1) "rename": تعديل اسم ملف غير واضح إلى اسم عربي أو واضح مع الحفاظ على الامتداد الأصلي.
            2) "move": نقل ملف إلى مجلد مناسب (مثل: فواتير، كتب_PDF، صور، مستندات، ملفات_عمل).
            3) "delete": اقتراح حذف ملفات مؤقتة أو فارغة أو مكررة واضحة فقط (بحذر شديد).

            أرجع النتيجة بصيغة JSON Array فقط بدون أي نص إضافي، بهذا الشكل:
            [
              {"action": "rename", "fileName": "IMG_123.jpg", "target": "صورة_مستند.jpg", "reason": "اسم غير واضح"},
              {"action": "move", "fileName": "كتاب.pdf", "target": "كتب_PDF", "reason": "تجميع ملفات PDF"},
              {"action": "delete", "fileName": "temp.tmp", "target": "", "reason": "ملف مؤقت"}
            ]
        """.trimIndent()

        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
        val url = URL(endpoint)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connectTimeout = 20_000
            readTimeout = 30_000
            doOutput = true
        }

        val body = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", prompt) })
                    })
                })
            })
        }

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }

        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val responseText = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        if (conn.responseCode !in 200..299) {
            throw RuntimeException("خطأ من Gemini (${conn.responseCode}): $responseText")
        }

        val root = JSONObject(responseText)
        val rawText = root
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")

        val startIdx = rawText.indexOf('[')
        val endIdx = rawText.lastIndexOf(']')
        if (startIdx == -1 || endIdx <= startIdx) return emptyList()

        val jsonArr = JSONArray(rawText.substring(startIdx, endIdx + 1))
        val proposals = mutableListOf<AiActionProposal>()
        for (i in 0 until jsonArr.length()) {
            val obj = jsonArr.getJSONObject(i)
            val action = obj.optString("action", "")
            val fileName = obj.optString("fileName", "")
            val target = obj.optString("target", "")
            val reason = obj.optString("reason", "")
            if (action.isNotBlank() && fileName.isNotBlank()) {
                proposals.add(
                    AiActionProposal(
                        action = action,
                        fileName = fileName,
                        newNameOrFolder = target,
                        reason = reason,
                        approved = action != "delete" // الحذف غير محدد تلقائياً للأمان
                    )
                )
            }
        }
        return proposals
    }

    private fun isReadableText(file: File): Boolean {
        val ext = file.extension.lowercase()
        return ext in setOf("txt", "md", "csv", "json", "log", "xml", "html")
    }
}
