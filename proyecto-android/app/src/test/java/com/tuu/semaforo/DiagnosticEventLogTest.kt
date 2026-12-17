package com.tuu.semaforo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
class DiagnosticEventLogTest {
    @Test fun limita_el_buffer_a_doscientos_eventos() {
        DiagnosticEventLog.resetForTests()
        repeat(230) { DiagnosticEventLog.record("INFO", "test", "event_$it") }
        assertEquals(200, DiagnosticEventLog.snapshot().size)
        assertEquals("event_30", DiagnosticEventLog.snapshot().first().event)
    }
    @Test fun sanitiza_delimitadores_y_saltos_de_linea() {
        DiagnosticEventLog.resetForTests()
        DiagnosticEventLog.record("ERROR", "native|inject", "bad\nline", "x|y")
        val item = DiagnosticEventLog.snapshot().single()
        assertTrue(!item.component.contains("|"))
        assertTrue(!item.event.contains("\n"))
        assertTrue(!item.code.contains("|"))
    }
}
