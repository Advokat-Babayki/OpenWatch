package com.openwatch.protocol

import com.openwatch.core.CommandOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

interface FrameLink {
    val incoming: Flow<ByteArray>
    suspend fun write(bytes: ByteArray)
}

/**
 * Serialises commands over a frame link and correlates DF/FD replies with the active request.
 * Unknown frames are exposed through [frames] for diagnostics and watch-initiated events.
 */
class HrySession(
    private val link: FrameLink,
    private val scope: CoroutineScope,
) {
    private class Pending(
        val command: Int,
        val key: Int,
        val expectData: Boolean,
        val result: CompletableDeferred<CommandOutcome>,
        val expectedKeys: Set<Int>,
        val startedAt: Long = System.currentTimeMillis(),
        val ackReceived: AtomicBoolean = AtomicBoolean(false),
    )

    private val mutex = Mutex()
    private val assembler = IncomingAssembler()
    private val pending = AtomicReference<Pending?>(null)
    private val frameFlow = MutableSharedFlow<HryFrame>(extraBufferCapacity = 64)
    private var collector: Job? = null

    val frames: SharedFlow<HryFrame> = frameFlow

    fun start() {
        if (collector?.isActive == true) return
        collector = scope.launch {
            link.incoming.collect { chunk ->
                for (message in assembler.feed(chunk)) dispatch(message)
            }
        }
    }

    fun stop() {
        collector?.cancel()
        collector = null
        assembler.reset()
        pending.getAndSet(null)?.result?.complete(CommandOutcome.NotConnected)
    }

    suspend fun execute(
        frame: HryFrame,
        expectData: Boolean = false,
        timeoutMs: Long = if (expectData) 6000L else 4000L,
        expectedKeys: Set<Int> = HryCodec.expectedResponseKeys(frame.command, frame.key),
    ): CommandOutcome = mutex.withLock {
        val request = Pending(frame.command, frame.key, expectData, CompletableDeferred(), expectedKeys)
        pending.set(request)
        try {
            val encoded = HryCodec.encode(frame)
            link.write(encoded)
            val received = withTimeoutOrNull(timeoutMs) { request.result.await() }
            // A device may ACK a query before sending the data frame. Keep waiting for the data;
            // an ACK alone is only a fallback result after the timeout.
            val outcome = received
                ?: if (request.ackReceived.get()) {
                    CommandOutcome.Acked(frame.command, frame.key)
                } else {
                    CommandOutcome.Timeout
                }
            if (outcome is CommandOutcome.Data) {
                // The vendor app acknowledges received data frames; without this the watch may repeat them.
                runCatching {
                    link.write(HryCodec.encodeAck(outcome.command, outcome.key, status = 1, auxiliary = 0))
                }
            }
            outcome
        } catch (error: Exception) {
            CommandOutcome.Failed(error.message ?: error.javaClass.simpleName)
        } finally {
            pending.compareAndSet(request, null)
        }
    }

    /** Acknowledge an unsolicited data frame (for example an activity history block). */
    suspend fun acknowledge(command: Int, key: Int) {
        runCatching { link.write(HryCodec.encodeAck(command, key, status = 1, auxiliary = 0)) }
    }

    private fun dispatch(message: Incoming) {
        when (message) {
            is Incoming.Ack -> {
                val ack = message.ack
                val request = pending.get()
                if (request != null && ack.command == request.command &&
                    (ack.key == request.key || ack.key == 0 || ack.key in request.expectedKeys)
                ) {
                    if (!ack.isSuccess) {
                        request.result.complete(CommandOutcome.Failed("ACK status ${ack.status}"))
                    } else if (request.expectData) {
                        // Do not complete: a DF response may follow. A repeated ACK is ignored.
                        request.ackReceived.set(true)
                    } else {
                        request.result.complete(CommandOutcome.Acked(ack.command, ack.key))
                    }
                }
            }
            is Incoming.Frame -> {
                val frame = message.frame
                frameFlow.tryEmit(frame)
                val request = pending.get()
                if (request != null && frame.command == request.command && frame.key in request.expectedKeys) {
                    request.result.complete(CommandOutcome.Data(frame.command, frame.key, frame.payload))
                }
            }
        }
    }
}
