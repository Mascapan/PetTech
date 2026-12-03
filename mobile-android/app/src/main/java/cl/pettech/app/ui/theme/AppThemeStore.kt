package cl.pettech.app.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Temas disponibles. El naranja es el predeterminado de PetTech. */
enum class AppTheme(val label: String) { NARANJA("Naranja"), GRIS("Gris") }

/**
 * Tema elegido por cada usuario en este teléfono. Se guarda por cuenta: si cierra sesión y vuelve a entrar
 * lo conserva, y otra persona que use el mismo teléfono ve su propio tema (o el naranja). No se envía al servidor.
 * Sin sesión (inicio de sesión, registro) siempre se ve el naranja.
 */
class AppThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("pettech_theme", Context.MODE_PRIVATE)
    private var userId: String? = null
    private val _theme = MutableStateFlow(AppTheme.NARANJA)
    val theme: StateFlow<AppTheme> = _theme.asStateFlow()

    /** Se llama cuando cambia la sesión: carga el tema del usuario que ingresó, o naranja si no hay sesión. */
    fun activate(userId: String?) {
        this.userId = userId
        _theme.value = userId?.let { id ->
            AppTheme.entries.firstOrNull { it.name == prefs.getString(key(id), null) }
        } ?: AppTheme.NARANJA
    }

    fun set(theme: AppTheme) {
        userId?.let { prefs.edit().putString(key(it), theme.name).apply() }
        _theme.value = theme
    }

    private fun key(id: String) = "theme_$id"
}
