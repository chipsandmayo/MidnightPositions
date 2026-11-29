package com.chipsandmayo.midnightpositions.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device text recognition (works offline). Rebuilds table rows by grouping recognised lines
 * that sit at the same height on the page, so a logbook row "date | time | lat | lon" comes back
 * as one string even when the columns are far apart.
 */
object TextScanner {

    suspend fun rowsFromImage(ctx: Context, uri: Uri): List<String> {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(ctx, uri) }
        return recognise(image)
    }

    suspend fun rowsFromPdf(ctx: Context, uri: Uri, maxPages: Int = 30): List<String> {
        val bitmaps = withContext(Dispatchers.IO) {
            val out = ArrayList<Bitmap>()
            val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: error("Can't open PDF")
            pfd.use { fd ->
                PdfRenderer(fd).use { r ->
                    for (i in 0 until minOf(r.pageCount, maxPages)) {
                        r.openPage(i).use { page ->
                            val scale = 2.5f
                            val bmp = Bitmap.createBitmap(
                                (page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            out.add(bmp)
                        }
                    }
                }
            }
            out
        }
        val rows = ArrayList<String>()
        for (b in bitmaps) {
            rows += recognise(InputImage.fromBitmap(b, 0))
            b.recycle()
        }
        return rows
    }

    private suspend fun recognise(image: InputImage): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text = recognizer.process(image).await()
            return toRows(text)
        } finally {
            recognizer.close()
        }
    }

    private class L(val text: String, val left: Int, val cy: Float, val h: Int)

    private fun toRows(text: Text): List<String> {
        val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val b = line.boundingBox ?: return@mapNotNull null
            L(line.text, b.left, b.exactCenterY(), b.height().coerceAtLeast(1))
        }.sortedBy { it.cy }
        if (lines.isEmpty()) return text.text.lines()

        val medianH = lines.map { it.h }.sorted()[lines.size / 2]
        val rows = ArrayList<MutableList<L>>()
        var rowCy = Float.NaN
        for (l in lines) {
            if (rows.isEmpty() || kotlin.math.abs(l.cy - rowCy) > medianH * 0.6f) {
                rows.add(mutableListOf(l)); rowCy = l.cy
            } else {
                val row = rows.last()
                row.add(l)
                rowCy = row.map { it.cy }.average().toFloat()
            }
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString("   ") { it.text } }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
        addOnCanceledListener { c.cancel() }
    }
}
