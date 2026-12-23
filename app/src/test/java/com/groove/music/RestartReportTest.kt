package com.groove.music

import com.groove.music.data.reportedReason
import org.junit.Assert.*
import org.junit.Test

class RestartReportTest {
    @Test fun acceptsBootReasonsWithoutInterpretingThem() {
        assertEquals("reboot,watchdog", reportedReason("reboot,watchdog\n"))
        assertEquals("kernel_panic", reportedReason("kernel_panic"))
    }
    @Test fun ignoresEmptyUnexpectedOrOversizeResponses() {
        assertNull(reportedReason(" "))
        assertNull(reportedReason("reboot\nother"))
        assertNull(reportedReason("x".repeat(81)))
    }
}
