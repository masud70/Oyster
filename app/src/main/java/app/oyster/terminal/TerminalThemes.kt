package app.oyster.terminal

import androidx.core.graphics.ColorUtils
import com.termux.terminal.TerminalColors
import org.json.JSONArray
import org.json.JSONObject
import java.util.Properties

/**
 * A colour theme for both the terminal and the app around it. The app's colours are
 * derived from [background], [foreground] and [accent], so every screen matches the
 * terminal.
 */
class TerminalTheme(
    val id: String,
    val name: String,
    val dark: Boolean,
    val background: Int,
    val foreground: Int,
    val cursor: Int,
    val accent: Int,
    /** The 16 ANSI colours: black, red, green, yellow, blue, magenta, cyan, white, then the bright ones. */
    val ansi: IntArray,
) {
    init { require(ansi.size == 16) }

    fun toProperties() = Properties().apply {
        setProperty("background", hex(background))
        setProperty("foreground", hex(foreground))
        setProperty("cursor", hex(cursor))
        ansi.forEachIndexed { i, c -> setProperty("color$i", hex(c)) }
    }

    private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)

    /** True for themes the user made; only those can be edited or deleted. */
    val isCustom: Boolean get() = id.startsWith(CUSTOM_PREFIX)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name)
        .put("background", background).put("foreground", foreground)
        .put("cursor", cursor).put("accent", accent)
        .put("ansi", JSONArray().apply { ansi.forEach { put(it) } })

    companion object {
        const val CUSTOM_PREFIX = "custom-"

        /** A theme from the user's colours; light or dark follows the background. */
        fun custom(id: String, name: String, background: Int, foreground: Int, cursor: Int, accent: Int, ansi: IntArray) =
            TerminalTheme(
                id, name, dark = ColorUtils.calculateLuminance(background) < 0.4,
                background or OPAQUE, foreground or OPAQUE, cursor or OPAQUE, accent or OPAQUE,
                IntArray(16) { ansi[it] or OPAQUE },
            )

        fun fromJson(o: JSONObject): TerminalTheme? = try {
            val a = o.getJSONArray("ansi")
            custom(
                o.getString("id"), o.getString("name"),
                o.getInt("background"), o.getInt("foreground"), o.getInt("cursor"), o.getInt("accent"),
                IntArray(16) { a.getInt(it) },
            )
        } catch (_: Exception) { null }

        private const val OPAQUE = 0xFF000000.toInt()
    }
}

object TerminalThemes {
    private fun c(vararg hex: Long) = IntArray(hex.size) { (hex[it] or 0xFF000000).toInt() }
    private fun rgb(hex: Long) = (hex or 0xFF000000).toInt()

    val Oyster = TerminalTheme(
        "oyster", "Oyster", dark = true,
        background = rgb(0x0B1A28), foreground = rgb(0xE8EEF3), cursor = rgb(0x5EEAD4), accent = rgb(0x5EEAD4),
        ansi = c(
            0x1B2B3A, 0xF2777A, 0x8FD694, 0xF7D57A, 0x7AB8F5, 0xC59AF2, 0x5EEAD4, 0xD3DFE8,
            0x6B8A9E, 0xFF9A9C, 0xB0EBB3, 0xFBE3A1, 0xA3CFFA, 0xDABDF7, 0x9BF3E4, 0xFFFFFF,
        ),
    )

    /**
     * Every theme keeps main text at 10:1 contrast or better against its background, and the
     * ANSI colours at 4.5:1 or better (WCAG) so prompts and `ls` colours stay readable. Two
     * exceptions: black, which programs use as a background, and bright black (dim text),
     * at 4.3:1 or better.
     */
    val all = listOf(
        Oyster,
        TerminalTheme(
            "midnight", "Midnight", dark = true,
            background = rgb(0x000000), foreground = rgb(0xE6E6E6), cursor = rgb(0x63E6BE), accent = rgb(0x63E6BE),
            ansi = c(
                0x1C1C1C, 0xFF6B6B, 0x69DB7C, 0xFFD43B, 0x74C0FC, 0xDA77F2, 0x63E6BE, 0xCED4DA,
                0x6C757D, 0xFF8787, 0x8CE99A, 0xFFE066, 0xA5D8FF, 0xE599F7, 0x96F2D7, 0xFFFFFF,
            ),
        ),
        TerminalTheme(
            "tokyo-night", "Tokyo Night", dark = true,
            background = rgb(0x16161E), foreground = rgb(0xC8D3F5), cursor = rgb(0xC0CAF5), accent = rgb(0x7AA2F7),
            ansi = c(
                0x2A2E42, 0xF7768E, 0x9ECE6A, 0xE0AF68, 0x7AA2F7, 0xBB9AF7, 0x7DCFFF, 0xA9B1D6,
                0x737AA2, 0xFF8FA3, 0xB9F27C, 0xFFC777, 0x8DB0FF, 0xC7A9FF, 0x9AD9FF, 0xD5DCF7,
            ),
        ),
        TerminalTheme(
            "catppuccin", "Catppuccin", dark = true,
            background = rgb(0x1E1E2E), foreground = rgb(0xCDD6F4), cursor = rgb(0xF5E0DC), accent = rgb(0xCBA6F7),
            ansi = c(
                0x45475A, 0xF38BA8, 0xA6E3A1, 0xF9E2AF, 0x89B4FA, 0xF5C2E7, 0x94E2D5, 0xBAC2DE,
                0x7F849C, 0xF38BA8, 0xA6E3A1, 0xF9E2AF, 0x89B4FA, 0xF5C2E7, 0x94E2D5, 0xA6ADC8,
            ),
        ),
        TerminalTheme(
            "dracula", "Dracula", dark = true,
            background = rgb(0x21222C), foreground = rgb(0xF8F8F2), cursor = rgb(0xF8F8F2), accent = rgb(0xBD93F9),
            ansi = c(
                0x44475A, 0xFF6E6E, 0x50FA7B, 0xF1FA8C, 0xBD93F9, 0xFF79C6, 0x8BE9FD, 0xF8F8F2,
                0x7F8AC0, 0xFF8A8A, 0x69FF94, 0xFFFFA5, 0xD6ACFF, 0xFF92DF, 0xA4FFFF, 0xFFFFFF,
            ),
        ),
        TerminalTheme(
            "gruvbox", "Gruvbox", dark = true,
            background = rgb(0x1D2021), foreground = rgb(0xEBDBB2), cursor = rgb(0xEBDBB2), accent = rgb(0xFABD2F),
            ansi = c(
                0x3C3836, 0xFB4934, 0xB8BB26, 0xFABD2F, 0x83A598, 0xD3869B, 0x8EC07C, 0xD5C4A1,
                0x928374, 0xFF6F5E, 0xCDD03A, 0xFFD157, 0x9DC0B3, 0xE5A0B3, 0xA6D493, 0xFBF1C7,
            ),
        ),
        TerminalTheme(
            "paper", "Paper", dark = false,
            background = rgb(0xFAFAF7), foreground = rgb(0x1F1F1F), cursor = rgb(0x0F766E), accent = rgb(0x0F766E),
            ansi = c(
                0x1F1F1F, 0xB42318, 0x1B6B2A, 0x8A5A00, 0x1557B0, 0x8E24AA, 0x00707A, 0x5C5C5C,
                0x6B6B6B, 0xC62828, 0x237A34, 0x9A6500, 0x1A63C4, 0x9C27B0, 0x00808A, 0x1A1A1A,
            ),
        ),
        TerminalTheme(
            "daylight", "Daylight", dark = false,
            background = rgb(0xFFFFFF), foreground = rgb(0x111111), cursor = rgb(0x0B57D0), accent = rgb(0x0B57D0),
            ansi = c(
                0x111111, 0xB3261E, 0x146C2E, 0x7A5600, 0x0B57D0, 0x8E24AA, 0x00677F, 0x5F6368,
                0x5F6368, 0xC5221F, 0x188038, 0x8A6100, 0x1A73E8, 0x9334E6, 0x007B83, 0x000000,
            ),
        ),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: Oyster

    /** Makes [theme] the colours of every terminal, including open ones. */
    fun apply(theme: TerminalTheme, openEmulators: List<com.termux.terminal.TerminalEmulator?> = emptyList()) {
        TerminalColors.COLOR_SCHEME.updateWith(theme.toProperties())
        for (e in openEmulators) e?.mColors?.reset()
    }
}
