package app.oyster.terminal

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The buffer helpers that let a tap move the cursor within the command being typed. */
@RunWith(AndroidJUnit4::class)
class InputStartDeviceTest {

    private fun emulator(columns: Int = 10, rows: Int = 4): TerminalEmulator {
        val output = object : TerminalOutput() {
            override fun write(data: ByteArray, offset: Int, count: Int) {}
            override fun titleChanged(oldTitle: String?, newTitle: String?) {}
            override fun onCopyTextToClipboard(text: String?) {}
            override fun onPasteTextFromClipboard() {}
            override fun onBell() {}
            override fun onColorsChanged() {}
        }
        return TerminalEmulator(output, columns, rows, 10, 20, 100, QuietClient)
    }

    private fun TerminalEmulator.feed(text: String) {
        val bytes = text.toByteArray()
        append(bytes, bytes.size)
    }

    @Test
    fun promptMarksWhereInputStarts() {
        val e = emulator()
        e.feed("root# \u001b]133;B\u0007echo")
        assertArrayEquals(intArrayOf(6, 0), e.screen.findInputStart(0, 0))
        assertEquals(10, e.screen.getTextEndColumn(0))
    }

    @Test
    fun clearingTheScreenForgetsTheMark() {
        val e = emulator()
        e.feed("root# \u001b]133;B\u0007ls\r\n")
        e.feed("\u001b[H\u001b[2J")
        assertNull(e.screen.findInputStart(0, 0))
    }

    @Test
    fun countsCharactersAcrossWrappedRowsAndWideCharacters() {
        val e = emulator(columns = 10)
        // "abcdefghij" fills row 0 and wraps; then a wide character (2 cells) and "z".
        e.feed("abcdefghij中z")
        assertEquals(true, e.screen.getLineWrap(0))
        // From column 8 of row 0 to column 3 of row 1: "ij", the wide character, "z".
        assertEquals(4, e.screen.countCharacters(8, 0, 3, 1))
        assertEquals(3, e.screen.getTextEndColumn(1))
    }

    @Test
    fun theMarkFollowsTheTextWhenTheWidthChanges() {
        val typed = emulator(columns = 20)
        typed.feed("projects# \u001b]133;B\u0007echo")
        typed.resize(8, 4, 10, 20)
        // "projects" fills row 0; "# echo" wraps onto row 1, so input starts at its column 2.
        assertArrayEquals(intArrayOf(2, 1), typed.screen.findInputStart(0, 1))

        val empty = emulator(columns = 20)
        empty.feed("root# \u001b]133;B\u0007")
        empty.resize(4, 4, 10, 20)
        assertArrayEquals(intArrayOf(2, 1), empty.screen.findInputStart(0, 1))
    }

    private object QuietClient : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {}
        override fun onTitleChanged(changedSession: TerminalSession) {}
        override fun onSessionFinished(finishedSession: TerminalSession) {}
        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {}
        override fun onPasteTextFromClipboard(session: TerminalSession?) {}
        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) {}
        override fun onTerminalCursorStateChange(state: Boolean) {}
        override fun setTerminalShellPid(session: TerminalSession, pid: Int) {}
        override fun getTerminalCursorStyle(): Int? = null
        override fun logError(tag: String?, message: String?) {}
        override fun logWarn(tag: String?, message: String?) {}
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
        override fun logStackTrace(tag: String?, e: Exception?) {}
        override fun hasLogLevelDebug() = false
        override fun hasLogLevelVerbose() = false
    }
}
