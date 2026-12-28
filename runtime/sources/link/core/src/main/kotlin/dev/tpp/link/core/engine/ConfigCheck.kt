package dev.tpp.link.core.engine

import dev.tpp.link.core.LinkConfig
import dev.tpp.link.core.TransportFacts

private const val MIN_PACKET = 20
private const val MAX_U16 = 65535
private const val MAX_U8 = 255
private const val MAX_CHANNELS = 16
private const val MAX_NAMES = 12256
private const val MAX_CODECS = 8
private const val MAX_STREAM_WINDOW = 15

/**
 * The limits of api.md 2 (the configuration of init, which the C core answers with INVALID_ARGUMENT): [check] throws
 * [IllegalArgumentException] for a settings object or transport facts that it refuses (Q23). A 0 stands for the
 * default where api.md says so.
 */
internal object ConfigCheck {
    /** Throws [IllegalArgumentException] naming the first value out of range. */
    fun check(
        config: LinkConfig,
        facts: TransportFacts,
    ) {
        sizes(config)
        counts(config)
        timers(config)
        names(config)
        require(config.streamWindow in 0..MAX_STREAM_WINDOW) { "stream_window ${config.streamWindow} is not 0..15" }
        require(Binding(facts).accepts(facts.mtu)) { "mtu ${facts.mtu} is below the minimum unit or above 65535" }
    }

    private fun sizes(config: LinkConfig) {
        require(config.maxPacket in MIN_PACKET..MAX_U16) { "max_packet ${config.maxPacket} is not 20..65535" }
        require(config.maxMessage in 1..MAX_U16) { "max_message ${config.maxMessage} is not 1..65535" }
        require(config.channels in 1..MAX_CHANNELS) { "channels ${config.channels} is not 1..16" }
    }

    private fun counts(config: LinkConfig) {
        require(config.rxSlots in 0..MAX_U8) { "rx_slots ${config.rxSlots} is not 0..255" }
        require(config.txSlots in 0..MAX_U8) { "tx_slots ${config.txSlots} is not 0..255" }
        require(config.maxCalls in 0..MAX_U8) { "max_calls ${config.maxCalls} is not 0..255" }
        require(config.fragWindow in 0..MAX_U8) { "frag_window ${config.fragWindow} is not 0..255" }
    }

    private fun timers(config: LinkConfig) {
        require(config.ackTimeoutMs in 0..MAX_U16) { "ack_timeout ${config.ackTimeoutMs} is not 0..65535" }
        require(config.reassemblyTimeoutMs in 0..MAX_U16) { "reassembly_timeout is not 0..65535" }
        require(config.retries in 0..MAX_U8) { "retries ${config.retries} is not 0..255" }
        require(config.setupTimeoutMs >= 0) { "setup_timeout ${config.setupTimeoutMs} is below 0 or above 2^31 - 1" }
    }

    private fun names(config: LinkConfig) {
        require(config.namesCount in 0..MAX_NAMES) { "names_count ${config.namesCount} is not 0..12256" }
        val digests = config.namesDigests.size
        require(digests == 0 || digests == config.namesCount + 1) { "$digests digests for ${config.namesCount} names" }
        require(config.codecs.size in 1..MAX_CODECS) { "${config.codecs.size} codecs, not 1..8" }
        require(config.codecs.all { it in 0..MAX_U8 }) { "a codec id is not 0..255" }
    }
}
