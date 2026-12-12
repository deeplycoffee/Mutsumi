package io.github.deeplycoffee.mutsumi

import io.github.deeplycoffee.mutsumi.capture.ProbeGate
import org.junit.Assert.*
import org.junit.Test
import javax.crypto.AEADBadTagException

class ProbeTest {
    @Test fun onlyExplicitSyntheticSourceAndCompleteMessage() {
        val message = "M02 TEST PAID 28.00"
        val gate = ProbeGate("test.source")
        assertNull(gate.read("test.source", message))
        gate.connected = true
        assertNull(gate.read("chat", message))
        assertNull(gate.read("test.source", null))
        assertNull(gate.read("test.source", "M02 TEST PAID ***"))
        assertNull(gate.read("test.source", "M02 TEST FAILED 28.00"))
        assertEquals(2800L, gate.read("test.source", message)?.minor)
        gate.connected = false
        assertNull(gate.read("test.source", message))
    }

    @Test fun portableAuthenticatedSample() {
        val payload = "咖啡,CNY,2800".toByteArray()
        val password = "synthetic-only".toCharArray()
        val archive = BackupProbe.seal(payload, password)
        assertFalse(archive.contentEquals(BackupProbe.seal(payload, password)))
        assertArrayEquals(payload, BackupProbe.open(archive, password))
        assertThrows(AEADBadTagException::class.java) { BackupProbe.open(archive, "wrong".toCharArray()) }
        archive[archive.lastIndex] = (archive.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { BackupProbe.open(archive, password) }
        assertThrows(IllegalArgumentException::class.java) { BackupProbe.open(ByteArray(5), password) }
    }
}
