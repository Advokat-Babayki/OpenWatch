package com.openwatch.protocol

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import com.openwatch.core.CommandOutcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class FakeLink : FrameLink {
    private val flow = MutableSharedFlow<ByteArray>(extraBufferCapacity = 16)
    val writes = mutableListOf<ByteArray>()
    override val incoming: Flow<ByteArray> = flow
    override suspend fun write(bytes: ByteArray) {
        writes += bytes
    }
    fun emit(bytes: ByteArray) {
        check(flow.tryEmit(bytes))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HrySessionTest {
    @Test
    fun `ack completes a write command`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()

        val job = async { session.execute(HryCommands.findWatch(true)) }
        runCurrent()
        assertEquals(1, link.writes.size)
        link.emit(HryCodec.encodeAck(0x02, 0x0B, status = 1))
        runCurrent()

        assertTrue(job.await() is CommandOutcome.Acked)
    }

    @Test
    fun `data response completes a query and is acknowledged`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()
        val payload = Hry.parseHex("AACEE182D982F0000000000000F06640")

        val job = async { session.execute(HryCommands.queryFeatures(), expectData = true) }
        runCurrent()
        link.emit(HryCodec.encode(0x19, 0x00, payload))
        runCurrent()

        val outcome = job.await()
        assertTrue(outcome is CommandOutcome.Data)
        assertContentEquals(payload, (outcome as CommandOutcome.Data).payload)
        assertEquals(2, link.writes.size, "request plus automatic data ACK")
        assertEquals(0x19, HryCodec.decodeAck(link.writes[1])?.command)
    }

    @Test
    fun `query waits for data after an ack`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()
        val payload = Hry.parseHex("AACEE182D982F0000000000000F06640")

        val job = async { session.execute(HryCommands.queryFeatures(), expectData = true, timeoutMs = 1_000) }
        runCurrent()
        link.emit(HryCodec.encodeAck(0x19, 0x00, status = 1))
        runCurrent()
        assertFalse(job.isCompleted, "ACK must not complete a data query")

        link.emit(HryCodec.encode(0x19, 0x00, payload))
        runCurrent()
        val outcome = job.await()
        assertTrue(outcome is CommandOutcome.Data)
        assertContentEquals(payload, (outcome as CommandOutcome.Data).payload)
    }

    @Test
    fun `ack-only query returns acked after timeout`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()

        val job = async { session.execute(HryCommands.queryFeatures(), expectData = true, timeoutMs = 100) }
        runCurrent()
        link.emit(HryCodec.encodeAck(0x19, 0x00, status = 1))
        runCurrent()
        assertFalse(job.isCompleted)
        advanceTimeBy(200)

        assertTrue(job.await() is CommandOutcome.Acked)
    }

    @Test
    fun `query times out when device stays silent`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()

        val job = async { session.execute(HryCommands.queryDeviceInfo(), expectData = true, timeoutMs = 100) }
        runCurrent()
        advanceTimeBy(200)

        assertEquals(CommandOutcome.Timeout, job.await())
    }

    @Test
    fun `corrupted notification does not complete the command`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()
        val corrupted = HryCodec.encode(0x19, 0x00, byteArrayOf(1, 2, 3))
        corrupted[5] = 0x7F

        val job = async { session.execute(HryCommands.queryFeatures(), expectData = true, timeoutMs = 100) }
        runCurrent()
        link.emit(corrupted)
        runCurrent()
        advanceTimeBy(200)

        assertEquals(CommandOutcome.Timeout, job.await())
    }

    @Test
    fun `stop completes pending command as not connected`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()

        val job = async { session.execute(HryCommands.findWatch(true), timeoutMs = 60_000) }
        runCurrent()
        session.stop()

        assertEquals(CommandOutcome.NotConnected, job.await())
    }

    @Test
    fun `unsolicited frame is exposed for diagnostics`() = runTest {
        val link = FakeLink()
        val session = HrySession(link, backgroundScope)
        session.start()
        val received = mutableListOf<HryFrame>()
        backgroundScope.launch { session.frames.collect { received += it } }
        runCurrent()

        link.emit(Hry.parseHex("DF0006F50C0101000101"))
        runCurrent()

        assertEquals(1, received.size)
        assertEquals(Hry.CMD_CONTROL, received[0].command)
    }
}
