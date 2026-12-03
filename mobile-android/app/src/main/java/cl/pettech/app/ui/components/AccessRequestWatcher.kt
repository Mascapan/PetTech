package cl.pettech.app.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cl.pettech.app.PetTechApp
import cl.pettech.app.data.access.AccessAlerts
import cl.pettech.app.data.sync.SyncWorker
import cl.pettech.app.domain.model.AccessRequest
import cl.pettech.app.domain.model.AccessStatus
import cl.pettech.app.domain.model.AppResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Cada cuánto se consulta la API mientras la app está en pantalla. */
private const val POLL_MS = 5_000L

/**
 * Con la app abierta (sesión de tutor), revisa las solicitudes de acceso cada pocos segundos.
 * Ante una solicitud nueva muestra la notificación del sistema y una ventana para autorizar (1 hora) o rechazar
 * sin salir de la pantalla actual. La decisión usa la misma API que la pantalla de solicitudes.
 */
@Composable
fun AccessRequestWatcher(onOpenAccess: () -> Unit) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as PetTechApp).container }
    val repo = container.accessRepository
    val pendingStore = container.pendingEntryStore
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val queue = remember { mutableStateListOf<AccessRequest>() }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Al entrar un tutor se (re)inicia la revisión en segundo plano cada ~1 minuto para cuando cierre la app.
    LaunchedEffect(Unit) { AccessAlerts.scheduleSoon(context) }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val pending = (repo.list(AccessStatus.PENDING) as? AppResult.Success)?.data
                if (pending != null) {
                    AccessAlerts.takeNew(context, pending).forEach {
                        AccessAlerts.notify(context, it)
                        queue.add(it)
                    }
                    // Si se respondió desde otra pantalla o venció, se quita de la ventana.
                    queue.removeAll { q -> pending.none { it.id == q.id } }
                    // Hay conexión: si quedaron registros hechos sin internet, se envían ahora (DEC-038).
                    if (pendingStore.count.value > 0) SyncWorker.schedule(context)
                }
                delay(POLL_MS)
            }
        }
    }

    val current = queue.firstOrNull() ?: return
    fun decide(approve: Boolean) {
        busy = true
        scope.launch {
            val result = if (approve) repo.approve(current.id) else repo.reject(current.id)
            busy = false
            queue.remove(current)
            val msg = when {
                result !is AppResult.Success -> "No se pudo registrar tu respuesta. Revisa la conexión e inténtalo de nuevo."
                approve -> "Autorizaste a ${current.clinicName} por 1 hora. Puedes revocarlo cuando quieras."
                else -> "Rechazaste la solicitud de ${current.clinicName}."
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) queue.remove(current) },
        title = { Text("Solicitud de acceso") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${current.professionalName}, de ${current.clinicName}, pide ver y registrar en la ficha clínica " +
                        "de ${current.petName ?: "tu mascota"} (${current.petCode}).",
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (current.reason.isNotBlank()) Text("Motivo: ${current.reason}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Si autorizas, el acceso dura 1 hora o hasta que el profesional finalice la atención.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = { decide(true) }, enabled = !busy) { Text("Autorizar 1 hora") } },
        dismissButton = {
            Column {
                TextButton(onClick = { decide(false) }, enabled = !busy) { Text("Rechazar") }
                TextButton(onClick = {
                    queue.remove(current)
                    onOpenAccess()
                }, enabled = !busy) { Text("Ver detalle") }
            }
        },
    )
}
