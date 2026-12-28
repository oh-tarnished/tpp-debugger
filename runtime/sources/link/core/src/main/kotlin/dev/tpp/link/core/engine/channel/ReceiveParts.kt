package dev.tpp.link.core.engine.channel

/** The parts of the receive side that the two receivers (acknowledged, best effort) share. */
internal class ReceiveParts(
    val slots: RxSlots,
    val admit: AdmissionSteps,
    val completion: Completion,
    val calls: CallLayer,
)
