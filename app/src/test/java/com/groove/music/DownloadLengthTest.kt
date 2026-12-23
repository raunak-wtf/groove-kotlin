package com.groove.music

import com.groove.music.data.downloadLength
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class DownloadLengthTest {
    @Test fun acceptsFullTracksWithAndWithoutContentLength() {
        assertEquals(9000L, downloadLength(200, 9000L, null))
        assertEquals(-1L, downloadLength(200, -1L, null))
        assertEquals(9000L, downloadLength(206, -1L, "bytes 0-8999/9000"))
    }

    @Test fun partialTracksCannotBePublishedAsComplete() {
        assertThrows(IOException::class.java) { downloadLength(206, 1000, "bytes 0-999/9000") }
        assertThrows(IOException::class.java) { downloadLength(206, -1, "bytes 500-8999/9000") }
        assertThrows(IOException::class.java) { downloadLength(206, 8500, "bytes 0-8999/9000") }
        assertThrows(IOException::class.java) { downloadLength(206, 9000, null) }
    }
}
