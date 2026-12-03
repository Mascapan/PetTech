package cl.pettech.app.data.repository

import cl.pettech.app.data.local.OfflineStore
import cl.pettech.app.data.local.Snapshot
import cl.pettech.app.data.remote.ApiErrorParser
import cl.pettech.app.data.remote.ApiService
import cl.pettech.app.data.remote.PetDto
import cl.pettech.app.data.remote.safeApiCall
import cl.pettech.app.data.remote.toDomain
import cl.pettech.app.data.remote.toRequest
import cl.pettech.app.domain.model.AppResult
import cl.pettech.app.domain.model.Pet
import cl.pettech.app.domain.model.PetForm
import kotlinx.serialization.builtins.ListSerializer
import retrofit2.HttpException

/** Acceso a las mascotas del tutor. El backend filtra siempre por el tutor del token. */
class PetRepository(
    private val api: ApiService,
    private val errors: ApiErrorParser,
    private val offline: OfflineStore,
) {
    /** Lista desde el servidor; si responde, se actualiza la copia sin conexión (DEC-036). */
    suspend fun list(): AppResult<List<Pet>> = safeApiCall(errors) {
        val dtos = api.listPets().results
        runCatching { offline.save(OfflineStore.PETS, petListSerializer, dtos) }
        dtos.map { it.toDomain() }
    }

    /** Última lista guardada en el teléfono, o null si nunca se cargó con internet. */
    suspend fun cachedList(): Snapshot<List<Pet>>? =
        offline.read(OfflineStore.PETS, petListSerializer)?.let { snap -> Snapshot(snap.data.map { it.toDomain() }, snap.savedAt) }

    suspend fun cachedPet(id: String): Snapshot<Pet>? =
        cachedList()?.let { snap -> snap.data.firstOrNull { it.id == id }?.let { Snapshot(it, snap.savedAt) } }

    suspend fun get(id: String): AppResult<Pet> = safeApiCall(errors) {
        api.getPet(id).toDomain()
    }

    suspend fun create(form: PetForm): AppResult<Pet> = safeApiCall(errors) {
        api.createPet(form.toRequest()).toDomain()
    }

    suspend fun update(id: String, form: PetForm): AppResult<Pet> = safeApiCall(errors) {
        api.updatePet(id, form.toRequest()).toDomain()
    }

    suspend fun delete(id: String): AppResult<Unit> = safeApiCall(errors) {
        val response = api.deletePet(id)
        if (!response.isSuccessful) throw HttpException(response)
        runCatching { offline.remove(OfflineStore.record(id)) }
        Unit
    }

    private companion object {
        val petListSerializer = ListSerializer(PetDto.serializer())
    }
}
