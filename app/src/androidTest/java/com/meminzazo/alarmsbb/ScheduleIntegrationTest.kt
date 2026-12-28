package com.meminzazo.alarmsbb

import android.graphics.*
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.meminzazo.alarmsbb.data.local.*
import com.meminzazo.alarmsbb.data.repository.ImageReader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class ScheduleIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun imageToAlarm() = runBlocking {
        val bitmap = Bitmap.createBitmap(1200, 400, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 52f }
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            drawText("25/12/2026", 50f, 110f, paint)
            drawText("07:00 - 15:00", 600f, 110f, paint)
            drawText("26/12/2026", 50f, 240f, paint)
            drawText("Descanso", 600f, 240f, paint)
        }
        val rows = ImageReader(context).recognize(bitmap, 120)
        assertEquals(rows.toString(), 2, rows.size)
        assertEquals(LocalDateTime.of(2026,12,25,5,0), rows.first().shift()?.alarm)
        assertTrue(rows.last().rest)
    }

    @Test fun reimportUpdatesDate() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, ScheduleDatabase::class.java).build()
        try {
            val dao = database.days()
            val day = DayEntity("2026-12-25", "07:00", null, 120, false)
            dao.save(listOf(day))
            dao.save(listOf(day.copy(start = "08:30")))
            assertEquals(LocalTime.of(6,30), dao.observe().first().single().shift().alarm?.toLocalTime())
        } finally {
            database.close()
        }
    }
}
