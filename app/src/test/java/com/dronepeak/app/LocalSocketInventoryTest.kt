package com.dronepeak.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSocketInventoryTest {

    private val unixHeader =
        "Num       RefCount Protocol Flags    Type St Inode Path"

    @Test
    fun `parses an abstract duss socket name`() {
        val text = """
            $unixHeader
            0000000000000000: 00000002 00000000 00010000 0001 01 12345 @/duss/mb/0x205
        """.trimIndent()

        val sockets = LocalSocketInventory.parseUnixSockets(text)

        assertEquals(1, sockets.size)
        assertEquals("@/duss/mb/0x205", sockets[0].name)
        assertEquals(12345L, sockets[0].inode)
        assertEquals("0001", sockets[0].typeHex)
    }

    @Test
    fun `unix socket names are distinct and sorted`() {
        val text = """
            $unixHeader
            0000000000000000: 00000002 00000000 00010000 0001 01 1 @/duss/mb/0x205
            0000000000000000: 00000002 00000000 00010000 0001 01 2 @/duss/mb/0x205
            0000000000000000: 00000002 00000000 00010000 0001 01 3 @/duss/mb/0x204
        """.trimIndent()

        val result = LocalSocketInventoryResult(
            procTcpListeners = emptyList(),
            procUdpSockets = emptyList(),
            unixSockets = LocalSocketInventory.parseUnixSockets(text),
            readableProcSources = emptyList(),
            errors = emptyList(),
            complete = false,
            durationMs = 0
        )

        assertEquals(listOf("@/duss/mb/0x204", "@/duss/mb/0x205"), result.unixSocketNames)
    }

    @Test
    fun `parses a tcp listener and converts its port`() {
        val text = """
              sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
               0: 0100007F:9C49 00000000:0000 0A 00000000:00000000 00:00000000 00000000  1000        0 12345 1
        """.trimIndent()

        val sockets = LocalSocketInventory.parseInetSockets(text, "tcp", listenersOnly = true)

        assertEquals(1, sockets.size)
        assertEquals(40009, sockets[0].port)
        assertEquals("0A", sockets[0].stateHex)
        assertEquals(1000, sockets[0].uid)
        assertEquals(12345L, sockets[0].inode)
    }

    @Test
    fun `does not report non-listening tcp sockets as listeners`() {
        val text = """
              sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
               0: 0100007F:9C49 0100007F:1F90 01 00000000:00000000 00:00000000 00000000  1000        0 12345 1
        """.trimIndent()

        assertTrue(LocalSocketInventory.parseInetSockets(text, "tcp", listenersOnly = true).isEmpty())
    }
}
