package cl.pettech.app.data

import cl.pettech.app.data.local.OfflineStore
import cl.pettech.app.ui.components.OfflineText
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Carnet sin conexión (DEC-036). En la app el cifrado es AES-GCM del Android Keystore; aquí se reemplaza
 * por un cifrado de prueba (XOR con marca) para verificar la lógica de archivos en la JVM.
 */
class OfflineStoreTest {

    private val names = ListSerializer(String.serializer())
    private val savedAt = Instant.parse("2026-11-18T19:40:00Z")
    private lateinit var dir: File
    private lateinit var store: OfflineStore

    private fun xor(bytes: ByteArray) = ByteArray(bytes.size) { (bytes[it].toInt() xor 0x5A).toByte() }

    @Before
    fun setUp() {
        dir = File(Files.createTempDirectory("offline").toFile(), "offline")
        store = OfflineStore(
            dir = dir,
            json = Json,
            encrypt = { byteArrayOf(MARK) + xor(it) },
            decrypt = { if (it.isEmpty() || it[0] != MARK) null else xor(it.copyOfRange(1, it.size)) },
            clock = { savedAt },
        )
    }

    @Test
    fun sinCopiaDevuelveNull() = runTest {
        assertNull(store.read(OfflineStore.PETS, names))
    }

    @Test
    fun guardaYLeeConLaFechaDeGuardado() = runTest {
        store.save(OfflineStore.PETS, names, listOf("Canela", "Simón"))
        val snap = store.read(OfflineStore.PETS, names)
        assertEquals(listOf("Canela", "Simón"), snap?.data)
        assertEquals(savedAt, snap?.savedAt)
    }

    @Test
    fun elArchivoNoQuedaEnTextoPlano() = runTest {
        store.save(OfflineStore.PETS, names, listOf("Canela"))
        val raw = File(dir, "pets.json").readBytes().toString(Charsets.UTF_8)
        assertFalse(raw.contains("Canela"))
    }

    @Test
    fun archivoAlteradoSeDescarta() = runTest {
        store.save(OfflineStore.PETS, names, listOf("Canela"))
        File(dir, "pets.json").writeBytes(byteArrayOf(9, 9, 9))
        assertNull(store.read(OfflineStore.PETS, names))
        assertFalse(File(dir, "pets.json").exists())
    }

    @Test
    fun fotosSeGuardanYLeen() = runTest {
        store.saveBytes(OfflineStore.photo("a1"), byteArrayOf(1, 2, 3))
        assertEquals(listOf<Byte>(1, 2, 3), store.readBytes(OfflineStore.photo("a1"))?.toList())
    }

    @Test
    fun unNombreConRutaNoSaleDeLaCarpeta() = runTest {
        store.save("../../fuera", names, listOf("x"))
        assertTrue(dir.listFiles()!!.isNotEmpty())
        assertFalse(File(dir.parentFile, "fuera.json").exists())
    }

    @Test
    fun clearBorraTodo() = runTest {
        store.save(OfflineStore.PETS, names, listOf("Canela"))
        store.saveBytes(OfflineStore.photo("a1"), byteArrayOf(1))
        store.clear()
        assertTrue(dir.listFiles()!!.isEmpty())
    }

    @Test
    fun textoDelAvisoSegunLaFecha() {
        val zone = ZoneId.of("America/Santiago")
        val now = Instant.parse("2026-11-18T20:00:00Z")
        assertEquals("hoy a las 16:40", OfflineText.savedAt(Instant.parse("2026-11-18T19:40:00Z"), now, zone))
        assertEquals("ayer a las 09:05", OfflineText.savedAt(Instant.parse("2026-11-17T12:05:00Z"), now, zone))
        assertEquals("el 15-11-2026 a las 18:00", OfflineText.savedAt(Instant.parse("2026-11-15T21:00:00Z"), now, zone))
    }

    private companion object {
        const val MARK: Byte = 1
    }
}
