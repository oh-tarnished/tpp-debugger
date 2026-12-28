package dev.tpp.debugger.engine.firmware

import dev.tpp.debugger.engine.contract.Contract
import link.LinkTable

/** Whether a link that speaks [contract] can update firmware: it must have the names of updates.proto and no others. */
fun speaksUpdates(contract: Contract): Boolean {
    val config = contract.config
    return config.namesCount == LinkTable.NAMES_COUNT && config.namesDigests == LinkTable.NAMES_DIGESTS && config.schemaDigest == LinkTable.SCHEMA_DIGEST
}

/** What the app does about the firmware now. */
enum class Doing {
    /** Asks the board how it is. */
    LOOKING,

    /** Offers and sends an image, and waits until the board has checked it. */
    SENDING,

    /** Lets the board start the new version, and waits for it. */
    INSTALLING,

    /** Tells the board that the new version stays. */
    KEEPING,

    /** Lets the board start the old version again. */
    GOING_BACK,

    /** Ends an update that was not installed. */
    CANCELLING,
}

/**
 * What is known about the firmware of a board. Everything in it came from the board.
 *
 * @property board what the board says of itself, or null before the first answer
 * @property attempt its latest update, or null
 * @property history the updates that it remembers, newest first
 * @property doing what the app does now, or null
 * @property bytesPerSecond how fast the board gets the image now, or 0
 * @property problem why the last step did not work, or null
 */
data class FirmwareView(
    val board: Board? = null,
    val attempt: Attempt? = null,
    val history: List<Attempt> = emptyList(),
    val doing: Doing? = null,
    val bytesPerSecond: Long = 0,
    val problem: String? = null,
)
