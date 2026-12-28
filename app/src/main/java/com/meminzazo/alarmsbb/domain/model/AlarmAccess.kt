package com.meminzazo.alarmsbb.domain.model

data class AlarmAccess(
    val notifications: Boolean,
    val exact: Boolean,
    val fullScreen: Boolean,
    val restricted: Boolean,
    val batteryExempt: Boolean
) {
    // Neither full-screen display nor a battery exemption is required by setAlarmClock.
    val canSchedule get() = notifications && exact
    val warning get() = when {
        !canSchedule -> "Faltan permisos para programar las alarmas."
        restricted -> "Android restringe AlarmsBB en segundo plano. Las alarmas podrían no sonar."
        !fullScreen -> "Falta permitir la pantalla completa al sonar."
        else -> null
    }

    val batteryStatus get() = when {
        restricted -> "Restringida"
        batteryExempt -> "Sin optimización"
        else -> "Optimización activa"
    }

    fun showSetup(seen: Boolean, samsung: Boolean) =
        !seen && (warning != null || !batteryExempt || samsung)
}
