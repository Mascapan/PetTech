package cl.pettech.app

import android.app.Application
import cl.pettech.app.data.access.AccessAlerts
import cl.pettech.app.data.reminders.ReminderWorker
import cl.pettech.app.data.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import cl.pettech.app.di.AppContainer

/** Punto de entrada de la aplicación: crea el contenedor de dependencias una sola vez. */
class PetTechApp : Application() {
    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Recordatorios de vacunas/controles (HU-06): canal + revisión diaria (el trabajo no hace nada sin sesión).
        ReminderWorker.createChannel(this)
        ReminderWorker.schedule(this)
        // Solicitudes de acceso de veterinarias: canal de aviso + revisión en segundo plano.
        AccessAlerts.createChannel(this)
        AccessAlerts.schedule(this)
        // Registros hechos sin internet (DEC-038): si quedaron pendientes, se envían apenas haya conexión.
        SyncWorker.createChannel(this)
        startupScope.launch {
            container.pendingEntryStore.refreshCount()
            if (container.pendingEntryStore.count.value > 0) SyncWorker.schedule(this@PetTechApp)
        }
    }
}
