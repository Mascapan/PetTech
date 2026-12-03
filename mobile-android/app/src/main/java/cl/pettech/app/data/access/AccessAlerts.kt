package cl.pettech.app.data.access

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.ExistingWorkPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.pettech.app.MainActivity
import cl.pettech.app.PetTechApp
import cl.pettech.app.R
import cl.pettech.app.data.reminders.ReminderWorker
import cl.pettech.app.data.session.SessionState
import cl.pettech.app.domain.model.AccessRequest
import cl.pettech.app.domain.model.AccessStatus
import cl.pettech.app.domain.model.AppResult
import cl.pettech.app.domain.model.Role
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Avisos de solicitudes de acceso a la ficha clínica (HU-17).
 * Sin servicios push (sin Firebase, CLAUDE.md): con la app abierta se consulta la API cada pocos segundos
 * (AccessRequestWatcher). Con la app cerrada, una revisión encadenada cada ~1 minuto (trabajo único que se
 * reprograma a sí mismo) más una periódica de 15 minutos como respaldo por si la cadena se corta (DEC-038).
 * Android puede postergarlas cuando el teléfono está en reposo profundo (Doze); eso solo lo evita un push real.
 * Cada solicitud se avisa una sola vez; la notificación no incluye datos clínicos.
 */
object AccessAlerts {
    const val CHANNEL_ID = "pettech_access"
    const val EXTRA_OPEN = "pettech.open"
    const val OPEN_ACCESS = "access"
    private const val PREFS = "pettech_access_alerts"
    private const val KEY_SEEN = "seen_ids"
    private const val PERIODIC = "pettech-access-check"
    private const val SOON = "pettech-access-soon"
    private const val SOON_DELAY_SECONDS = 60L

    /** Pide a la navegación abrir la pantalla de solicitudes (al tocar la notificación). */
    val openAccessRequested = MutableStateFlow(false)

    fun handleIntent(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_OPEN) == OPEN_ACCESS) openAccessRequested.value = true
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID, "Solicitudes de acceso a la ficha", NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = "Aviso cuando una veterinaria pide ver la ficha clínica de tu mascota." }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<AccessCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
        scheduleSoon(context)
    }

    /** Próxima revisión en ~1 minuto (cuando haya internet). Cada ejecución programa la siguiente. */
    fun scheduleSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<AccessCheckWorker>()
            .setInitialDelay(SOON_DELAY_SECONDS, TimeUnit.SECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, request)
    }

    /** Devuelve las solicitudes pendientes que aún no se habían avisado y las marca como avisadas. */
    fun takeNew(context: Context, pending: List<AccessRequest>): List<AccessRequest> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty()
        val fresh = pending.filter { it.status == AccessStatus.PENDING && it.id !in seen }
        if (fresh.isNotEmpty()) {
            // Solo se guardan los ids aún pendientes más los nuevos, para que la lista no crezca sin límite.
            val keep = (seen.intersect(pending.map { it.id }.toSet()) + fresh.map { it.id }).take(200).toSet()
            prefs.edit().putStringSet(KEY_SEEN, keep).apply()
        }
        return fresh
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    @android.annotation.SuppressLint("MissingPermission") // se verifica con ReminderWorker.canNotify()
    fun notify(context: Context, req: AccessRequest) {
        if (!ReminderWorker.canNotify(context)) return
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, OPEN_ACCESS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pet = req.petName ?: "tu mascota"
        val text = "${req.professionalName} (${req.clinicName}) pide ver la ficha clínica de $pet. Toca para autorizar o rechazar."
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Solicitud de acceso a la ficha")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(context).notify(req.id.hashCode(), notification)
    }
}

/** Revisión en segundo plano de solicitudes pendientes (cada 15 minutos, cuando hay sesión de tutor). */
class AccessCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as PetTechApp).container
        val session = container.sessionManager.state.first { it !is SessionState.Loading }
        if (session !is SessionState.LoggedIn || session.user.role != Role.TUTOR) return Result.success()
        val pending = (container.accessRepository.list(AccessStatus.PENDING) as? AppResult.Success)?.data
        if (pending != null) {
            AccessAlerts.takeNew(applicationContext, pending).forEach { AccessAlerts.notify(applicationContext, it) }
        }
        // De paso, si quedaron registros hechos sin internet, se intenta enviarlos (DEC-038).
        if (container.pendingEntryStore.count.value > 0) cl.pettech.app.data.sync.SyncWorker.schedule(applicationContext)
        // Mantiene la cadena de revisiones mientras haya un tutor con sesión iniciada.
        AccessAlerts.scheduleSoon(applicationContext)
        return Result.success()
    }
}
