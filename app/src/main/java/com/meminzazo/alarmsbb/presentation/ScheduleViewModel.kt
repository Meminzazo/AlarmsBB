package com.meminzazo.alarmsbb.presentation

import android.net.Uri
import androidx.lifecycle.*
import com.meminzazo.alarmsbb.data.repository.ImageReader
import com.meminzazo.alarmsbb.domain.model.*
import com.meminzazo.alarmsbb.domain.repository.ScheduleRepository
import com.meminzazo.alarmsbb.domain.usecase.RosterIssue
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.time.LocalDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val repo: ScheduleRepository,
    private val reader: ImageReader
) : ViewModel() {
    val alarms = repo.alarms.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val editing = MutableStateFlow<Alarm?>(null)
    val defaults = repo.defaults.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val editingDefaults = MutableStateFlow<AlarmProfile?>(null)

    fun edit(alarm: Alarm) {
        editing.value = alarm.forEditing(LocalDateTime.now()).resolved(defaults.value ?: return)
    }

    fun saveDefaults(profile: AlarmProfile) = runTask("No se pudieron guardar los ajustes generales.") {
        repo.saveDefaults(profile)
        editingDefaults.value = null
        message.value = "Ajustes generales guardados."
    }

    fun updatePreferences(edit: Alarm) = runTask("La alarma cambió. Vuelve a abrirla e inténtalo de nuevo.") {
        repo.updatePreferences(edit)
        editing.value = null
    }

    fun changeWake(shift: Shift, edit: Alarm) = runTask("El turno cambió o la hora ya pasó. Revisa el horario.") {
        repo.changeWake(shift, edit)
        editing.value = null
    }

    fun put(alarm: Alarm) = runTask("No se pudo programar la alarma. Revisa los permisos.") {
        repo.put(alarm)
        editing.value = null
    }

    fun delete(id: String) = runTask("No se pudo eliminar la alarma.") {
        repo.delete(id)
        editing.value = null
    }

    fun restore() {
        viewModelScope.launch {
            try {
                repo.restore()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message.value = "No se pudieron recuperar las alarmas. Revisa los permisos."
            }
        }
    }

    val days = repo.days.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val draft = MutableStateFlow<List<Draft>?>(null)
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    private fun runTask(error: String, task: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (e: RosterIssue) {
                message.value = e.reason
            } catch (_: Exception) {
                message.value = error
            } finally {
                busy.value = false
            }
        }
    }

    fun read(uri: Uri) = runTask("No se pudo leer la imagen. Prueba con otra captura.") {
        val options = repo.settings.first()
        val rows = reader.read(uri, options.lead, options.personName)
        if (rows.isEmpty()) message.value = "No se detectaron turnos. Puedes agregarlos manualmente."
        draft.value = rows.ifEmpty { listOf(Draft(lead = options.lead)) }
    }

    fun save(rows: List<Shift>) = runTask("Revisa los turnos y las alarmas. No se pudo completar el guardado.") {
        val now = LocalDateTime.now()
        if (rows.any { it.movedFrom != null && !it.upcoming(now) }) {
            message.value = "Elige una hora de despertar futura para mover el turno."
            return@runTask
        }
        val upcoming = rows.filter { it.upcoming(now) }
        if (upcoming.isEmpty()) {
            message.value = "No hay turnos ni descansos pendientes para guardar."
            return@runTask
        }
        repo.save(upcoming)
        draft.value = null
        message.value = if (upcoming.size == rows.size) "Horario guardado."
            else "Horario guardado. Se omitieron los días y avisos pasados."
    }

    fun configure(value: Settings) = runTask("No se pudieron guardar los ajustes.") {
        repo.configure(value)
    }
}
