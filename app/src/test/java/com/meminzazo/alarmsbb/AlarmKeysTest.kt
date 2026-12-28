package com.meminzazo.alarmsbb

import android.view.KeyEvent
import com.meminzazo.alarmsbb.alarm.VolumeAction
import com.meminzazo.alarmsbb.alarm.volumeAction
import com.meminzazo.alarmsbb.domain.model.Alarm
import com.meminzazo.alarmsbb.domain.model.AlarmProfile
import org.junit.Assert.*
import org.junit.Test

class AlarmKeysTest {
    private val alarm = Alarm(date = "2026-12-28", time = "10:00")
    private val up = KeyEvent.KEYCODE_VOLUME_UP
    private val down = KeyEvent.KEYCODE_VOLUME_DOWN

    @Test fun volumeUpSnoozesAndVolumeDownDismisses() {
        assertEquals(VolumeAction.SNOOZE, volumeAction(alarm, up, KeyEvent.ACTION_DOWN, 0))
        assertEquals(VolumeAction.DISMISS, volumeAction(alarm, down, KeyEvent.ACTION_DOWN, 0))
    }

    @Test fun unavailableSnoozeNeverDismisses() {
        for (current in listOf(alarm.copy(snoozes = 3), alarm.resolved(AlarmProfile(limit = 0)))) {
            assertEquals(VolumeAction.UNAVAILABLE, volumeAction(current, up, KeyEvent.ACTION_DOWN, 0))
            assertEquals(VolumeAction.DISMISS, volumeAction(current, down, KeyEvent.ACTION_DOWN, 0))
        }
    }

    @Test fun ignoresReleaseAndHeldKeysEvenIfAnotherAlarmStarts() {
        for (key in listOf(up, down)) {
            assertEquals(VolumeAction.CONSUME, volumeAction(alarm, key, KeyEvent.ACTION_UP, 0))
            assertEquals(VolumeAction.CONSUME, volumeAction(alarm.copy(id = "next"), key, KeyEvent.ACTION_DOWN, 1))
        }
    }

    @Test fun otherKeysAndNormalVolumeRemainAvailable() {
        assertNull(volumeAction(null, up, KeyEvent.ACTION_DOWN, 0))
        assertNull(volumeAction(null, down, KeyEvent.ACTION_DOWN, 0))
        assertNull(volumeAction(alarm, KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN, 0))
    }
}
