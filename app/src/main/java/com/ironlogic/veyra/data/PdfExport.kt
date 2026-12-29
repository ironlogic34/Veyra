package com.ironlogic.veyra.data

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import com.ironlogic.veyra.util.Format
import java.io.File
import java.io.OutputStream

/** Pins as A4 notes: subject, chapter, lecture, then each pin with its picture and drawing. */
object PdfExport {
    private const val WIDTH = 595
    private const val HEIGHT = 842
    private const val MARGIN = 40f

    private class Pages(val doc: PdfDocument) {
        private var number = 0
        private var page: PdfDocument.Page? = null
        var y = MARGIN
        lateinit var canvas: Canvas

        fun next() {
            finish()
            val info = PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, ++number).create()
            page = doc.startPage(info).also { canvas = it.canvas }
            y = MARGIN
        }

        /** Starts a new page when [height] no longer fits on this one. */
        fun room(height: Float) {
            if (y + height > HEIGHT - MARGIN) next()
        }

        fun finish() {
            page?.let { doc.finishPage(it) }
            page = null
        }

        /** Wrapped text, carried over to the next page line by line. */
        fun text(value: String, paint: TextPaint, indent: Float = 0f, gap: Float = 2f) {
            if (value.isEmpty()) return
            val width = (WIDTH - 2 * MARGIN - indent).toInt()
            val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, width).build()
            val line = paint.fontSpacing
            for (i in 0 until layout.lineCount) {
                room(line)
                val part = value.substring(layout.getLineStart(i), layout.getLineEnd(i)).trimEnd()
                canvas.drawText(part, MARGIN + indent, y - paint.ascent(), paint)
                y += line
            }
            y += gap
        }
    }

    private fun style(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    fun write(
        out: OutputStream,
        groups: List<Pair<Pair<String, String>, List<Pin>>>,
        labels: Map<String, PinLabel>,
        imageOf: (Pin) -> File?,
    ) {
        val subjectStyle = style(20f, 0xFF1A1B26.toInt(), bold = true)
        val chapterStyle = style(14f, 0xFF4B3FBF.toInt(), bold = true)
        val videoStyle = style(10f, 0xFF6B7080.toInt())
        val nameStyle = style(12f, 0xFF15161C.toInt(), bold = true)
        val noteStyle = style(11f, 0xFF2E303A.toInt())
        val metaStyle = style(10f, 0xFF6B7080.toInt())
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)

        val doc = PdfDocument()
        try {
            val pages = Pages(doc)
            pages.next()
            var subject: String? = null
            groups.forEach { (place, pins) ->
                if (place.first != subject) {
                    subject = place.first
                    pages.room(90f)
                    pages.text(place.first, subjectStyle, gap = 6f)
                }
                pages.room(70f)
                pages.text(place.second, chapterStyle, gap = 6f)
                var video: String? = null
                pins.forEach { pin ->
                    if (pin.videoTitle != video) {
                        video = pin.videoTitle
                        pages.room(50f)
                        pages.text(pin.videoTitle, videoStyle, gap = 4f)
                    }
                    pages.room(44f)
                    val label = labels[pin.label]
                    dot.color = (label?.color ?: 0xFF8B7CFF).toInt()
                    pages.canvas.drawCircle(MARGIN + 4f, pages.y + 6f, 4f, dot)
                    val meta = listOfNotNull(
                        label?.name,
                        Format.time(pin.positionMs),
                        if (pin.resolved) "solved" else null,
                    ).joinToString(" · ")
                    pages.text(meta, metaStyle, indent = 14f)
                    pages.text(pin.name, nameStyle, indent = 14f)
                    pages.text(pin.note, noteStyle, indent = 14f)
                    imageOf(pin)?.takeIf { it.isFile }?.let { picture(pages, it, pin.strokes) }
                    pages.y += 10f
                }
            }
            pages.finish()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private fun picture(pages: Pages, file: File, strokes: List<DrawStroke>) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 900) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return
        val scale = minOf(320f / bitmap.width, 200f / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        pages.room(h + 6f)
        val area = RectF(MARGIN + 14f, pages.y + 3f, MARGIN + 14f + w, pages.y + 3f + h)
        val canvas = pages.canvas
        canvas.drawBitmap(bitmap, null, area, Paint(Paint.FILTER_BITMAP_FLAG))
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.save()
        canvas.clipRect(area)
        strokes.forEach { stroke ->
            val p = stroke.points
            if (p.size < 2) return@forEach
            pen.color = stroke.color.toInt()
            if (stroke.highlighter) pen.alpha = 97
            pen.strokeWidth = stroke.width * w * (if (stroke.highlighter) 4f else 1f)
            val path = Path()
            path.moveTo(area.left + p[0] * w, area.top + p[1] * h)
            if (p.size < 4) path.lineTo(area.left + p[0] * w + 0.1f, area.top + p[1] * h)
            var i = 2
            while (i + 1 < p.size) {
                path.lineTo(area.left + p[i] * w, area.top + p[i + 1] * h)
                i += 2
            }
            canvas.drawPath(path, pen)
        }
        canvas.restore()
        pages.y += h + 6f
        bitmap.recycle()
    }
}
