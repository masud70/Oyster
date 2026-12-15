package app.oyster.terminal.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TarIONormalizeTest {
    @Test
    fun keepsOrdinaryPaths() {
        assertEquals("usr/bin/bash", TarIO.normalize("./usr/bin/bash"))
        assertEquals("etc", TarIO.normalize("etc/"))
        assertEquals("a/b", TarIO.normalize("a//./b"))
    }

    @Test
    fun rejectsPathsThatEscapeTheTarget() {
        assertNull(TarIO.normalize("../evil"))
        assertNull(TarIO.normalize("usr/../../evil"))
        assertNull(TarIO.normalize("./"))
        assertNull(TarIO.normalize(""))
    }

    @Test
    fun absolutePathsStayInsideTheTarget() {
        assertEquals("etc/passwd", TarIO.normalize("/etc/passwd"))
    }
}
