package dev.tpp.updates

import dev.tpp.link.Link
import dev.tpp.link.LinkState
import dev.tpp.link.udp.Udp
import dev.tpp.link.udp.UdpOptions
import dev.tpp.updates.core.Version
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import link.LinkTable
import tpp.updates.v1.link.UpdatesLink
import java.net.BindException
import java.net.InetSocketAddress

private const val TRIES = 100
private const val TRY_MS = 20L
private const val RESTART_MS = 300L

/** The bytes that a flash writes at once; a power cut loses what came after the last whole block. */
private const val BLOCK = 4096L

/**
 * A pretend board for tests: the scripted device of runtime-kotlin with a UDP socket on 127.0.0.1. Its power can be cut:
 * the socket is gone without a goodbye, and the bytes after the last block of flash are lost.
 */
class PretendBoard(
    private val port: Int,
    private val peer: Int,
) : AutoCloseable {
    private val life = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val behavior =
        Behavior().apply {
            restartMs = RESTART_MS
            healthMs = RESTART_MS
        }
    private val device = ScriptedDevice(life, testCrypto(), behavior, ::off, ::on)
    private var power: CoroutineScope? = null
    private var link: Link? = null

    /** The version that runs. */
    val running: String get() = device.running.toString()

    /** The state of the latest attempt, or null. */
    val state: String? get() = device.attempts.lastOrNull()?.state?.name

    /** The bytes of the latest attempt that are in the flash. */
    val offset: Long get() = device.attempts.lastOrNull()?.offset ?: 0

    /** How many attempts it began. */
    val attempts: Int get() = device.attempts.size

    /** How many chunks arrived again although they were in the flash. */
    val repeats: Int get() = behavior.dropped

    /** How long a chunk takes to write. */
    var chunkMs: Long by behavior::chunkDelayMs

    /** Whether a phone is connected. */
    val connected: Boolean get() = link?.state?.value is LinkState.Open

    /** The new image starts the old one again, as one that crashes in its trial. */
    fun crashesInTrial() {
        behavior.trial = Trial.ROLLS_BACK
    }

    /** Switches it on. */
    @Synchronized
    fun on() {
        if (power != null) return
        val fresh = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        power = fresh
        val made = runBlocking { open(fresh) }
        link = made
        device.serve(UpdatesLink.use(made, updatesCodecs()))
    }

    // The socket of the life before may need a moment to go.
    private suspend fun open(scope: CoroutineScope): Link {
        var last: BindException? = null
        repeat(TRIES) {
            try {
                return Udp.connect("127.0.0.1:$peer", LinkTable.config(), scope, UdpOptions(local = InetSocketAddress("127.0.0.1", port)))
            } catch (taken: BindException) {
                last = taken
                delay(TRY_MS)
            }
        }
        throw checkNotNull(last)
    }

    /** Switches it off, without a goodbye. */
    @Synchronized
    fun off() {
        power?.cancel()
        power = null
        link = null
    }

    /** Cuts the power: what was not in a whole block of the flash is lost. */
    fun cutPower() {
        val now = power
        off()
        runBlocking { now?.coroutineContext?.job?.join() }
        val open = device.attempts.lastOrNull { !it.ended } ?: return
        val kept = open.offset - open.offset % BLOCK
        val bytes = open.buffer.toByteArray().copyOf(kept.toInt())
        open.buffer.reset()
        open.buffer.write(bytes)
        open.offset = kept
    }

    override fun close() {
        off()
        life.cancel()
    }

    /** The files of releases. */
    companion object {
        /** The version that the board runs at first. */
        val OLD: String = V1.toString()

        /** Makes the manifest file for [image], signed with the test key that everybody knows (RFC 8032, TEST 1). */
        fun manifestFor(
            image: ByteArray,
            version: String = V2.toString(),
            badSignature: Boolean = false,
        ): ByteArray {
            val signed = release(image, Version.parse(version), flip = badSignature).manifest
            val key = ByteArray(Int.SIZE_BYTES) { (signed.keyId shr (Byte.SIZE_BITS * it)).toByte() }
            return key + signed.body + signed.signature
        }

        /** An image of [size] bytes. */
        fun image(size: Int): ByteArray = imageBytes(size)
    }
}
