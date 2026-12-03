package cl.pettech.app.data.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.pettech.app.MainActivity
import cl.pettech.app.PetTechApp
import cl.pettech.app.R
import cl.pettech.app.data.reminders.ReminderWorker
import cl.pettech.app.data.session.SessionState
import cl.pettech.app.domain.model.AppResult
import cl.pettech.app.domain.model.RecordTarget
import cl.pettech.app.domain.model.Role
import cl.pettech.app.domain.model.isConnectivity
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Envía al servidor los antecedentes registrados sin conexión (DEC-038).
 * WorkManager lo ejecuta apenas el teléfono vuelve a tener internet, aunque la app esté cerrada.
 * Al terminar avisa con una notificación cuántos registros quedaron sincronizados.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as PetTechApp).container
        val session = container.sessionManager.state.first { it !is SessionState.Loading }
        if (session !is SessionState.LoggedIn || session.user.role != Role.TUTOR) return Result.success()
        val store = container.pendingEntryStore
        val repo = container.clinicalRecordRepository
        val synced = mutableMapOf<String, Int>()
        var rejected = 0
        for (item in store.all()) {
            when (val r = repo.sendPending(item)) {
                is AppResult.Success -> {
                    store.remove(item.clientRef)
                    synced[item.petId] = (synced[item.petId] ?: 0) + 1
                }
                is AppResult.Failure -> {
                    if (r.error.isConnectivity) return Result.retry() // vuelve a intentarlo más tarde
                    // El servidor lo rechazó (p. ej. la mascota ya no existe): no se reintenta para siempre.
                    store.remove(item.clientRef)
                    rejected++
                }
            }
        }
        if (synced.isNotEmpty() || rejected > 0) {
            // Actualiza la copia local de las fichas sincronizadas y avisa al tutor.
            val names = synced.keys.mapNotNull { petId ->
                repo.load(RecordTarget.Owner(petId))
                container.petRepository.cachedPet(petId)?.data?.name
            }
            notifySynced(applicationContext, synced.values.sum(), names, rejected)
        }
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "pettech_sync"
        private const val WORK = "pettech-sync-pending"
        private const val NOTIFICATION_ID = 7301

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val channel = NotificationChannel(
                CHANNEL_ID, "Sincronización de la ficha", NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Aviso cuando lo que registraste sin internet se guarda en tu ficha." }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** Programa el envío: se ejecuta cuando haya internet (de inmediato si ya hay). */
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        }

        @android.annotation.SuppressLint("MissingPermission") // se verifica con ReminderWorker.canNotify()
        private fun notifySynced(context: Context, count: Int, petNames: List<String>, rejected: Int) {
            if (!ReminderWorker.canNotify(context)) return
            val who = petNames.distinct().joinToString(", ")
            val text = buildString {
                if (count > 0) {
                    append(if (count == 1) "Se guardó 1 registro" else "Se guardaron $count registros")
                    append(" que hiciste sin internet")
                    if (who.isNotBlank()) append(" en la ficha de $who")
                    append(".")
                }
                if (rejected > 0) {
                    if (isNotEmpty()) append(" ")
                    append("$rejected no se pudo guardar; revisa la ficha.")
                }
            }
            val open = PendingIntent.getActivity(
                context, 2,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Información actualizada y sincronizada")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
