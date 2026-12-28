package dev.tpp.link.core.engine.control

import dev.tpp.link.core.LinkEventCode
import dev.tpp.link.core.engine.channel.ChannelEnv

/** The names, schema and codecs that two sides agree on when the peer's SETUP is processed (spec 9). */
internal class Agreement(
    private val env: ChannelEnv,
) {
    private val config = env.services.config

    /** The NAMES TLV that I send (spec 8.5, Q30): k = min(own n, peer n) if I have its digest, else own n. */
    fun ownNames(): Pair<Int, UInt> {
        val own = config.namesCount
        val agreed = minOf(own, env.session.peer.namesCount)
        val k =
            when {
                agreed == 0 -> 0
                agreed < config.namesDigests.size -> agreed
                else -> own
            }
        return k to (if (k == 0) 0u else config.namesDigests.getOrElse(k) { 0u })
    }

    /**
     * Computes the agreement of [info], writes it into the session, and reports what differs in the order of spec 8.6:
     * NAMES_DIFFER, SCHEMAS_DIFFER, NO_COMMON_CODEC.
     */
    fun apply(info: SetupInfo) {
        val session = env.session
        val agreed = minOf(config.namesCount, session.peer.namesCount)
        val (ownK, ownDigest) = ownNames()
        val namesOk = agreed == 0 || (ownK == agreed && info.namesCount == agreed && ownDigest == info.namesDigest)
        session.agreedNames = if (namesOk) agreed else 0
        session.schemasEqual = info.schema == config.schemaDigest
        session.txCodec = config.codecs.firstOrNull { it in info.codecs } ?: -1
        session.rxCodec = info.codecs.firstOrNull { it in config.codecs } ?: -1
        if (!namesOk) env.reporter.event(LinkEventCode.NAMES_DIFFER)
        if (!session.schemasEqual) env.reporter.event(LinkEventCode.SCHEMAS_DIFFER)
        if (session.txCodec < 0) env.reporter.event(LinkEventCode.NO_COMMON_CODEC)
    }
}
