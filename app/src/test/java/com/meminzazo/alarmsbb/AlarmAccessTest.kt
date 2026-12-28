package com.meminzazo.alarmsbb

import com.meminzazo.alarmsbb.domain.model.AlarmAccess
import org.junit.Assert.*
import org.junit.Test

class AlarmAccessTest {
    private val ready = AlarmAccess(notifications = true, exact = true, fullScreen = true,
        restricted = false, batteryExempt = true)

    @Test fun missingPermissionBlocksSchedulingAndKeepsWarningAfterDismissal() {
        for (missing in listOf(ready.copy(notifications = false), ready.copy(exact = false))) {
            assertFalse(missing.canSchedule)
            assertTrue(missing.showSetup(seen = false, samsung = false))
            assertFalse(missing.showSetup(seen = true, samsung = false))
            assertNotNull(missing.warning)
        }
    }

    @Test fun returningWithBothPermissionsRestoresScheduling() {
        val missing = ready.copy(notifications = false, exact = false)
        val partial = missing.copy(notifications = true)
        assertFalse(partial.canSchedule)
        val restored = partial.copy(exact = true)
        assertTrue(restored.canSchedule)
        assertNull(restored.warning)
    }

    @Test fun optimizationIsOptionalForAnExactAlarm() {
        val optimized = ready.copy(batteryExempt = false)
        assertTrue(optimized.canSchedule)
        assertNull(optimized.warning)
        assertTrue(optimized.showSetup(seen = false, samsung = false))
    }

    @Test fun backgroundRestrictionWarnsEvenIfBatteryExempt() {
        val restricted = ready.copy(restricted = true, fullScreen = false)
        assertTrue(restricted.canSchedule)
        assertTrue(restricted.warning!!.contains("segundo plano"))
        assertEquals("Restringida", restricted.batteryStatus)
    }

    @Test fun fullScreenIsIndependentOfAlarmScheduling() {
        val limited = ready.copy(fullScreen = false)
        assertTrue(limited.canSchedule)
        assertTrue(limited.warning!!.contains("pantalla completa"))
    }

    @Test fun samsungChecklistShownOnceEvenIfAndroidReportsNoRestrictions() {
        assertTrue(ready.showSetup(seen = false, samsung = true))
        assertFalse(ready.showSetup(seen = true, samsung = true))
        assertFalse(ready.showSetup(seen = false, samsung = false))
    }
}
