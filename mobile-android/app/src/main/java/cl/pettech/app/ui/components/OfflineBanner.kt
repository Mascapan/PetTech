package cl.pettech.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Textos del modo sin conexión (DEC-036). Separado de la vista para poder probarlo en la JVM. */
object OfflineText {
    private val time = DateTimeFormatter.ofPattern("HH:mm")
    private val day = DateTimeFormatter.ofPattern("dd-MM-yyyy")

    /** "hoy a las 16:40", "ayer a las 09:05" o "el 15-11-2026 a las 18:00". */
    fun savedAt(savedAt: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val saved = savedAt.atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val date: LocalDate = saved.toLocalDate()
        val whenText = when (date) {
            today -> "hoy"
            today.minusDays(1) -> "ayer"
            else -> "el ${saved.format(day)}"
        }
        return "$whenText a las ${saved.format(time)}"
    }

    fun banner(savedAt: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String =
        "Sin conexión. Estás viendo la copia guardada ${savedAt(savedAt, now, zone)}. " +
            "Puede no incluir cambios recientes. Lo que agregues quedará guardado y se sincronizará al volver internet."
}

/** Aviso de que la información viene de la copia del teléfono, con opción de reintentar. */
@Composable
fun OfflineBanner(savedAt: Instant, onRetry: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    val message = OfflineText.banner(savedAt)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = message },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📴", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(12.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
            if (onRetry != null) {
                TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Reintentar")
                }
            }
        }
    }
}
