package app.oyster.terminal

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import kotlin.reflect.KProperty

/** User preferences, observable from Compose and saved immediately. */
class Settings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var fontSizeSp by pref("font_size_sp", 13, SharedPreferences::getInt) { putInt(it.first, it.second) }
    var extraKeys by pref("extra_keys", true, SharedPreferences::getBoolean) { putBoolean(it.first, it.second) }
    var keepScreenOn by pref("keep_screen_on", false, SharedPreferences::getBoolean) { putBoolean(it.first, it.second) }
    var sharedStorage by pref("shared_storage", false, SharedPreferences::getBoolean) { putBoolean(it.first, it.second) }

    /** The Linux system opened last (its id), which the app opens again at launch. */
    var lastLinux by pref("last_linux", "debian", { k, d -> getString(k, d) ?: d }) { putString(it.first, it.second) }
    var bellVibrates by pref("bell_vibrates", true, SharedPreferences::getBoolean) { putBoolean(it.first, it.second) }
    var themeId by pref("theme", TerminalThemes.Oyster.id, { k, d -> getString(k, d) ?: d }) { putString(it.first, it.second) }
    /** One of TerminalEmulator.TERMINAL_CURSOR_STYLE_*: 0 block, 1 underline, 2 bar. */
    var cursorStyle by pref("cursor_style", 0, SharedPreferences::getInt) { putInt(it.first, it.second) }
    /** How the prompt shows the current folder: one of the [PromptPath] values. */
    var promptPath by pref("prompt_path", PromptPath.NAME, { k, d -> getString(k, d) ?: d }) { putString(it.first, it.second) }
    /** Show "root@oyster:" / "android:" before the folder in the prompt. */
    var promptShowsUser by pref("prompt_shows_user", false, SharedPreferences::getBoolean) { putBoolean(it.first, it.second) }
    /** Keep the prompt at the bottom of the screen, next to the keyboard. */
    var promptAtBottom by pref("prompt_at_bottom", true, SharedPreferences::getBoolean) { putBoolean(it.first, it.second) }

    /** What is behind the terminal: one of the [BackgroundStyle] values. */
    var backgroundStyle by pref("background_style", BackgroundStyle.PEARL, { k, d -> getString(k, d) ?: d }) { putString(it.first, it.second) }
    /** How strongly the built-in Pearl background shows, 0..1. */
    var pearlStrength by pref("pearl_strength", 0.7f, SharedPreferences::getFloat) { putFloat(it.first, it.second) }
    /** How strongly the background photo shows through the terminal, 0..1. */
    var backgroundOpacity by pref("background_opacity", 0.35f, SharedPreferences::getFloat) { putFloat(it.first, it.second) }
    /** Changes whenever a new background image is saved; 0 means no image. */
    var backgroundVersion by pref("background_version", 0, SharedPreferences::getInt) { putInt(it.first, it.second) }

    /** Themes the user made in Appearance, in the order they were made. */
    var customThemes by mutableStateOf(loadCustomThemes())
        private set

    val theme: TerminalTheme get() = customThemes.firstOrNull { it.id == themeId } ?: TerminalThemes.byId(themeId)

    /** Adds [theme], or replaces the custom theme with the same id. */
    fun saveCustomTheme(theme: TerminalTheme) {
        val index = customThemes.indexOfFirst { it.id == theme.id }
        customThemes = if (index < 0) customThemes + theme else customThemes.toMutableList().also { it[index] = theme }
        storeCustomThemes()
    }

    fun deleteCustomTheme(id: String) {
        customThemes = customThemes.filter { it.id != id }
        storeCustomThemes()
        if (themeId == id) themeId = TerminalThemes.Oyster.id
    }

    private fun loadCustomThemes(): List<TerminalTheme> = try {
        val array = JSONArray(prefs.getString("custom_themes", "[]"))
        (0 until array.length()).mapNotNull { TerminalTheme.fromJson(array.getJSONObject(it)) }
    } catch (_: Exception) { emptyList() }

    private fun storeCustomThemes() {
        val array = JSONArray().apply { customThemes.forEach { put(it.toJson()) } }
        prefs.edit { putString("custom_themes", array.toString()) }
    }

    private fun <T> pref(
        key: String,
        default: T,
        read: SharedPreferences.(String, T) -> T,
        write: SharedPreferences.Editor.(Pair<String, T>) -> Unit,
    ) = PrefState(prefs.read(key, default)) { value -> prefs.edit { write(key to value) } }

    class PrefState<T>(initial: T, private val save: (T) -> Unit) {
        private var state by mutableStateOf(initial)
        operator fun getValue(thisRef: Any?, property: KProperty<*>): T = state
        operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state = value
            save(value)
        }
    }

    /**
     * Tells running shells the prompt style; they read this file at every prompt.
     * One line: the [PromptPath] value, then "user" or "nouser".
     */
    fun writePromptStyle(paths: AppPaths) {
        val user = if (promptShowsUser) "user" else "nouser"
        try { paths.promptPathFile.writeText("$promptPath $user\n") } catch (_: Exception) {}
    }

    companion object {
        const val MIN_FONT_SP = 8
        const val MAX_FONT_SP = 28
    }
}

/** How the prompt shows the current folder, e.g. in /root/projects. */
object PromptPath {
    /** Just the folder: `projects` */
    const val NAME = "name"
    /** The whole path: `/root/projects` */
    const val FULL = "full"
    /** The path with the home folder as ~: `~/projects` */
    const val SHORT = "short"
}

/** What is drawn behind the terminal. */
object BackgroundStyle {
    /** Oyster's own picture, drawn from the app icon in the theme's colours. */
    const val PEARL = "pearl"
    /** A photo the user chose. */
    const val PHOTO = "photo"
    /** Just the theme's background colour. */
    const val NONE = "none"
}
