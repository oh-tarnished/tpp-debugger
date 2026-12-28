package dev.tpp.updates.core

/**
 * Where the bytes of an image come from, supplied by the application: a file, a download, memory. The host reads it
 * in chunks.
 */
public interface ImageSource {
    /** The size of the image in bytes. */
    public val size: Long

    /**
     * [length] bytes from [offset], at most to the end of the image; the host asks only for ranges inside [size]. It
     * may be read again,
     * in any order: a resume starts where the device says, not where the host stopped.
     */
    public suspend fun read(
        offset: Long,
        length: Int,
    ): ByteArray
}

/**
 * Takes the record of each attempt on every change (tracking.md section 2); the application stores it. The host keeps
 * none of its own.
 */
public fun interface RecordSink {
    /**
     * Called with the latest [record] of an attempt. A sink that throws does not stop the update: the host reports it
     * as an event.
     */
    public suspend fun record(record: AttemptRecord)
}

/** UTC milliseconds for the records: the host's own clock, since the device has none. */
public fun interface UpdatesClock {
    /** The time now, in milliseconds since 1970-01-01T00:00:00Z. */
    public fun nowMs(): Long
}

/** [ImageSource] over a byte array. */
public class MemoryImage(
    private val bytes: ByteArray,
) : ImageSource {
    override val size: Long get() = bytes.size.toLong()

    override suspend fun read(
        offset: Long,
        length: Int,
    ): ByteArray = bytes.copyOfRange(offset.toInt(), minOf(bytes.size.toLong(), offset + length).toInt())
}
