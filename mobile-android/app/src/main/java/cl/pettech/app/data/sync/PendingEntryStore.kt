package cl.pettech.app.data.sync

import cl.pettech.app.data.local.OfflineStore
import cl.pettech.app.data.remote.EntryWriteRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Antecedente que el tutor registró sin conexión y que espera ser enviado al servidor. */
@Serializable
data class PendingEntry(
    /** Identificador generado en el teléfono: el servidor lo usa para no duplicar si el envío se repite. */
    val clientRef: String,
    val petId: String,
    val request: EntryWriteRequest,
    val createdAtMillis: Long,
)

/**
 * Cola de antecedentes por sincronizar (DEC-038). Se guarda cifrada junto con la copia sin conexión
 * (misma clave del Keystore) y se borra al cerrar sesión, igual que el resto de los datos locales.
 */
class PendingEntryStore(private val offline: OfflineStore) {
    private val mutex = Mutex()
    private val serializer = ListSerializer(PendingEntry.serializer())
    private val _count = MutableStateFlow(0)

    /** Cantidad total de registros esperando internet (para avisos en pantalla). */
    val count: StateFlow<Int> = _count.asStateFlow()

    suspend fun all(): List<PendingEntry> = mutex.withLock { readUnlocked() }

    suspend fun forPet(petId: String): List<PendingEntry> = all().filter { it.petId == petId }

    suspend fun add(entry: PendingEntry) = mutex.withLock {
        val list = readUnlocked().filterNot { it.clientRef == entry.clientRef } + entry
        offline.save(OfflineStore.PENDING, serializer, list)
        _count.value = list.size
    }

    suspend fun remove(clientRef: String) = mutex.withLock {
        val list = readUnlocked().filterNot { it.clientRef == clientRef }
        offline.save(OfflineStore.PENDING, serializer, list)
        _count.value = list.size
    }

    /** Actualiza el contador al iniciar la app (la cola sobrevive a cierres de la app). */
    suspend fun refreshCount() {
        _count.value = all().size
    }

    fun onCleared() {
        _count.value = 0
    }

    private suspend fun readUnlocked(): List<PendingEntry> =
        offline.read(OfflineStore.PENDING, serializer)?.data.orEmpty()
}
