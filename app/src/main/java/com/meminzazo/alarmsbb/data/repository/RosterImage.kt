package com.meminzazo.alarmsbb.data.repository

import android.graphics.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import com.meminzazo.alarmsbb.domain.usecase.*
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

/** Enlarges small spreadsheet text and keeps a separate OCR slot for each cell. */
internal class RosterImage(bitmap: Bitmap) {
    private val width = bitmap.width
    private val height = bitmap.height
    private val pixels = IntArray(width * height).also {
        bitmap.getPixels(it, 0, width, 0, 0, width, height)
    }

    fun grid() = RosterGrid.locate(width, height) { x, y ->
        val color = pixels[y * width + x]
        val high = maxOf(Color.red(color), Color.green(color), Color.blue(color))
        val low = minOf(Color.red(color), Color.green(color), Color.blue(color))
        // Also accept thin grey rules after JPEG scaling, but not blue/green fills.
        Color.alpha(color) > 128 && (high < 90 || (high < 155 && high - low < 45))
    }

    private fun prepare(area: Area, retry: Boolean): Bitmap {
        val inset = (area.height / 11).coerceAtLeast(2).coerceAtMost(area.height / 3)
        val w = area.width - 2 * inset.coerceAtMost(area.width / 5)
        val h = area.height - 2 * inset
        val tones = IntArray(w * h) { index ->
            val x = area.left + (area.width - w) / 2 + index % w
            val y = area.top + inset + index / w
            val pixel = pixels[y * width + x]
            (Color.red(pixel) * 3 + Color.green(pixel) * 6 + Color.blue(pixel)) / 10
        }
        // White lettering on green (descanso), dark names on blue and orange hours on white.
        val background = tones.sortedArray()[tones.size / 2]
        for (i in tones.indices) {
            val contrast = abs(tones[i] - background)
            val level = if (retry) {
                // Suppress compression noise and strengthen pale blue digits.
                if (contrast >= 42) 0 else 255
            } else (255 - contrast * 3).coerceAtLeast(0)
            tones[i] = Color.rgb(level, level, level)
        }
        return Bitmap.createBitmap(tones, w, h, Bitmap.Config.ARGB_8888)
    }

    suspend fun recognize(reader: TextRecognizer, areas: List<Area>, retry: Boolean = false): List<String> {
        val stride = 112
        return areas.chunked(20).flatMap { batch ->
            val sheet = Bitmap.createBitmap(960, batch.size * stride, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            batch.forEachIndexed { i, area ->
                val crop = prepare(area, retry)
                val scale = minOf((if (retry) 88f else 72f) / crop.height, 920f / crop.width)
                val y = (i + 0.5f) * stride
                val dx = crop.width * scale / 2
                val dy = crop.height * scale / 2
                canvas.drawBitmap(crop, null, RectF(480f - dx, y - dy, 480f + dx, y + dy), paint)
                crop.recycle()
            }
            val result = reader.process(InputImage.fromBitmap(sheet, 0)).await()
            val bySlot = result.textBlocks.flatMap { it.lines }.flatMap { it.elements }
                .groupBy { (it.boundingBox?.centerY() ?: -stride) / stride }
            batch.indices.map { i ->
                bySlot[i].orEmpty().sortedBy { it.boundingBox?.left }.joinToString(" ") { it.text }
            }
        }
    }
}
