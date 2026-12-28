package com.meminzazo.alarmsbb.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import com.meminzazo.alarmsbb.domain.model.Draft
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.meminzazo.alarmsbb.domain.usecase.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import kotlin.math.ceil

class ImageReader @Inject constructor(@param:ApplicationContext private val context: Context) {
    suspend fun read(uri: Uri, lead: Int, personName: String) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" && uri.authority != "${context.packageName}.updates")
        require(context.contentResolver.getType(uri)?.startsWith("image/") == true)
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            decoder.setTargetSampleSize(ceil(largest / 3000.0).toInt().coerceAtLeast(1))
        }
        recognize(bitmap, lead, personName)
    }

    suspend fun recognize(bitmap: Bitmap, lead: Int, personName: String = ""): List<Draft> {
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = RosterImage(bitmap)
            image.grid()?.let { grid ->
                return ReadRoster.read(grid, lead, personName,
                    retry = { image.recognize(reader, it, retry = true) }
                ) { image.recognize(reader, it) }
            }
            val result = reader.process(InputImage.fromBitmap(bitmap, 0)).await()
            val cells = result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                line.boundingBox?.let { Cell(line.text, it.left, it.centerY(), it.height()) }
            }
            val lines = ReadSchedule.rows(cells)
            if (ReadRoster.looksShared(lines)) {
                throw RosterIssue("No pude separar las columnas. Usa una captura completa, recta y con los bordes visibles.")
            }
            return ReadSchedule.parse(lines, java.time.LocalDate.now(), lead)
        } finally {
            reader.close()
        }
    }
}
