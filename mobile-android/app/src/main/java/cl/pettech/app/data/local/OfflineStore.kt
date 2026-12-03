package cl.pettech.app.data.local

import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Copia guardada en el teléfono y el momento en que se obtuvo del servidor. */
data class Snapshot<T>(val data: T, val savedAt: Instant)

/**
 * Carnet sin conexión (DEC-036): copia local de lo último que el tutor vio con internet
 * (sus mascotas, cada ficha clínica y sus fotos), para mostrarlo al instante y sin red.
 *
 * - Solo lectura: sin conexión no se crean registros ni se aprueban accesos (evita conflictos de sincronización).
 * - Solo datos del tutor: la ficha que consulta un profesional NUNCA se guarda, porque su acceso debe
 *   verificarse en cada operación y poder revocarse (RNF-10).
 * - Cifrado con una clave del Android Keystore (AES-256/GCM), igual que la sesión (MASVS-STORAGE):
 *   son datos de salud. Un archivo alterado o de otra instalación se descarta.
 * - Se borra completa al cerrar sesión o cuando la sesión vence.
 *
 * El cifrado se recibe como funciones para poder probar esta clase en la JVM sin Android.
 */
class OfflineStore(
    private val dir: File,
    private val json: Json,
    private val encrypt: (ByteArray) -> ByteArray,
    private val decrypt: (ByteArray) -> ByteArray?,
    private val clock: () -> Instant = Instant::now,
) {
    /** Formato del archivo (antes de cifrar): "PT1", la fecha de guardado (epoch ms) y el JSON, en líneas. */
    suspend fun <T> save(name: String, serializer: KSerializer<T>, value: T) = withContext(Dispatchers.IO) {
        val plain = "$FORMAT\n${clock().toEpochMilli()}\n${json.encodeToString(serializer, value)}"
        writeAtomic(fileFor("$name.json"), encrypt(plain.toByteArray(Charsets.UTF_8)))
    }

    suspend fun <T> read(name: String, serializer: KSerializer<T>): Snapshot<T>? = withContext(Dispatchers.IO) {
        val file = fileFor("$name.json")
        if (!file.exists()) return@withContext null
        val snapshot = runCatching {
            val plain = decrypt(file.readBytes())?.toString(Charsets.UTF_8) ?: return@runCatching null
            val parts = plain.split('\n', limit = 3)
            if (parts.size != 3 || parts[0] != FORMAT) return@runCatching null
            Snapshot(json.decodeFromString(serializer, parts[2]), Instant.ofEpochMilli(parts[1].toLong()))
        }.getOrNull()
        if (snapshot == null) file.delete() // dañado, de otra versión o de otra clave: no sirve
        snapshot
    }

    suspend fun saveBytes(name: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        writeAtomic(fileFor("$name.bin"), encrypt(bytes))
    }

    suspend fun readBytes(name: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = fileFor("$name.bin")
        if (!file.exists()) return@withContext null
        val bytes = runCatching { decrypt(file.readBytes()) }.getOrNull()
        if (bytes == null) file.delete()
        bytes
    }

    suspend fun remove(name: String) = withContext(Dispatchers.IO) {
        fileFor("$name.json").delete()
        fileFor("$name.bin").delete()
    }

    /** Borra todo (cierre de sesión). */
    suspend fun clear() = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun fileFor(fileName: String): File {
        // Los nombres vienen de ids del servidor: se limpian para no salir de la carpeta.
        val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").replace("..", "_").trimStart('.').ifEmpty { "_" }
        return File(dir, safe)
    }

    @Synchronized
    private fun writeAtomic(target: File, bytes: ByteArray) {
        dir.mkdirs()
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    companion object {
        private const val FORMAT = "PT1"
        const val PETS = "pets"
        const val PENDING = "pending-entries"
        fun record(petId: String) = "record-$petId"
        fun photo(attachmentId: String) = "photo-$attachmentId"
    }
}
