package dev.tpp.debugger.engine.serial

import dev.tpp.debugger.engine.session.ConnectProblem
import dev.tpp.debugger.engine.session.Connector
import dev.tpp.debugger.engine.session.ProblemKind
import dev.tpp.debugger.engine.session.Target
import dev.tpp.link.DownReason
import dev.tpp.link.Link
import dev.tpp.link.Ownership
import dev.tpp.link.Transport
import dev.tpp.link.core.LinkConfig
import dev.tpp.link.startLink
import kotlinx.coroutines.CoroutineScope

/** Connects to a board on a cable. [open] opens its port, or throws a [ConnectProblem]. */
class SerialConnector(
    private val open: suspend (Target) -> SerialPort,
) : Connector {
    override suspend fun connect(
        target: Target,
        config: LinkConfig,
        scope: CoroutineScope,
        watch: (Transport) -> Transport,
    ): Link = startLink(scope, config, watch(SerialTransport(open(target), scope)), Ownership.OWNED)

    override fun explain(reason: DownReason): ConnectProblem =
        if (reason is CableGone) {
            ConnectProblem("The cable was pulled, or the board restarted. Connect again.", ProblemKind.CABLE)
        } else {
            super.explain(reason)
        }
}
