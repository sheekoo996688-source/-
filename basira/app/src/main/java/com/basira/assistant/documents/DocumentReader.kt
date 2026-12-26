package com.basira.assistant.documents

import android.content.Context
import android.net.Uri
import android.text.Html
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

object DocumentReader {
    fun read(context: Context, uri: Uri): String {
        PDFBoxResourceLoader.init(context)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("تعذر فتح الملف")
        val name = (context.contentResolver.getType(uri) ?: uri.lastPathSegment ?: "").lowercase()
        val text = when {
            name.contains("pdf") -> readPdf(bytes)
            name.contains("word") || name.endsWith(".docx") -> readDocx(bytes)
            name.contains("epub") -> readEpub(bytes)
            name.contains("msword") || name.endsWith(".doc") -> throw IllegalArgumentException("صيغة DOC القديمة غير مدعومة؛ استخدم ملف DOCX")
            name.startsWith("text/") || name.endsWith(".txt") -> String(bytes, Charsets.UTF_8)
            else -> throw IllegalArgumentException("صيغة الملف غير مدعومة")
        }
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) throw IllegalArgumentException("النص غير واضح أو غير موجود في الملف")
        return clean
    }

    private fun readPdf(bytes: ByteArray): String = PDDocument.load(bytes).use { document ->
        PDFTextStripper().getText(document)
    }

    private fun readDocx(bytes: ByteArray): String {
        val xml = readZipEntry(bytes, "word/document.xml") ?: throw IllegalArgumentException("ملف Word غير صالح")
        return xmlText(xml)
    }

    private fun readEpub(bytes: ByteArray): String {
        val result = StringBuilder()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.lowercase()
                if ((name.endsWith(".xhtml") || name.endsWith(".html")) && !entry.isDirectory) {
                    val html = zip.readBytes().toString(Charsets.UTF_8)
                    result.append(Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString()).append(' ')
                }
            }
        }
        return result.toString()
    }

    private fun readZipEntry(bytes: ByteArray, wanted: String): String? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return null
                if (entry.name == wanted) return zip.readBytes().toString(Charsets.UTF_8)
            }
        }
    }

    private fun xmlText(xml: String): String {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray()).bufferedReader())
        val text = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.TEXT -> text.append(parser.text).append(' ')
                XmlPullParser.END_TAG -> if (parser.name == "w:p" || parser.name == "p") text.append('\n')
            }
            event = parser.next()
        }
        return text.toString()
    }
}
