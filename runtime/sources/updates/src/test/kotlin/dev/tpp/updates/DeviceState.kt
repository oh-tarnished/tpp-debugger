package dev.tpp.updates

import dev.tpp.updates.core.AttemptStatus
import dev.tpp.updates.core.Manifest
import dev.tpp.updates.core.UpdateReason
import dev.tpp.updates.core.UpdateState
import dev.tpp.updates.core.Version
import java.io.ByteArrayOutputStream

/** What the scripted device does when the trial begins. */
internal enum class Trial {
    /** It stays in TRIAL until the host confirms. */
    WAIT_FOR_HOST,

    /** It confirms by itself a little later. */
    SELF_CONFIRMS,

    /** It starts the old image again (TRIAL_RESET): the new image never ran long enough. */
    ROLLS_BACK,
}

/** The knobs of the scripted device; a test turns them before or during a run. */
internal class Behavior {
    /** A reason that every offer is refused with (the precheck hook says BUSY, for instance), or null. */
    var refuseOffer: UpdateReason? = null

    /** The time the device takes for each chunk it writes. */
    var chunkDelayMs = 0L

    /** From the reply of ApplyUpdate to the new image running. */
    var restartMs = 3000L

    /** What happens in the trial. */
    var trial = Trial.WAIT_FOR_HOST

    /** False: the device confirms by itself only, and the host may not (CONFIRM_SELF). */
    var hostConfirm = true

    /** False: the device does not bring the session up again after a restart (nobody is connected). */
    var reconnects = true

    /** The largest chunk the device takes. */
    var maxChunk = 240

    /** How many times each call arrived, by name. */
    val arrived = HashMap<String, Int>()

    /** The time from the confirm of the host to the end of the health check: until then the answer is TRIAL. */
    var healthMs = 1000L

    /** True: the device takes no byte, as one whose flash does not write. */
    var stall = false

    /** Names of calls whose reply is lost: the handler runs, the session is cut before the reply (each once). */
    val loseReply = HashSet<String>()

    /** Chunks written. */
    var written = 0

    /** Chunks dropped as repeats. */
    var dropped = 0
}

/** One attempt on the scripted device. */
internal class Att(
    val id: Int,
    val body: ByteArray,
    val manifest: Manifest,
    val previous: Version,
) {
    var state = UpdateState.OFFERED
    var hostOk = false
    var reason = UpdateReason.UNSPECIFIED
    var offset = 0L
    val buffer = ByteArrayOutputStream()

    /** True for CONFIRMED, ROLLED_BACK and FAILED. */
    val ended get() = state == UpdateState.CONFIRMED || state == UpdateState.ROLLED_BACK || state == UpdateState.FAILED

    /** What InspectUpdateStatus says of it. */
    fun status() =
        AttemptStatus(
            id,
            state,
            reason,
            offset,
            manifest.imageSize,
            previous,
            manifest.version,
            manifest.imageDigest,
            manifest.securityVersion,
        )
}
