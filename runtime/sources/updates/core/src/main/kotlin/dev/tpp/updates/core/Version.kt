package dev.tpp.updates.core

private const val BYTES = 8
private const val U8 = 0xFF
private const val U16 = 0xFFFF
private const val U32 = 0xFFFFFFFFL
private const val MAX_U8 = 255L
private const val MAX_U16 = 65535L
private const val BYTE_BITS = 8
private const val AT_REVISION = 2
private const val AT_BUILD = 4
private const val BUILD_BYTES = 4
private const val FIELDS = 4

/**
 * A version of an image: four unsigned numbers, the layout of MCUboot's own version (manifest.md section 1).
 *
 * Two versions are compared field by field, [major] first and [build] last, which is the unsigned number
 * major * 2^56 + minor * 2^48 + revision * 2^32 + build; it is never one signed integer (manifest.md section 4).
 *
 * @property major 0 to 255
 * @property minor 0 to 255
 * @property revision 0 to 65535
 * @property build 0 to 4294967295
 */
public data class Version(
    public val major: Int,
    public val minor: Int,
    public val revision: Int,
    public val build: Long,
) : Comparable<Version> {
    init {
        require(major in 0..U8 && minor in 0..U8 && revision in 0..U16 && build in 0..U32) {
            "a field of $this is out of range"
        }
    }

    override fun compareTo(other: Version): Int =
        compareValuesBy(this, other, Version::major, Version::minor, Version::revision, Version::build)

    /** The 8 bytes of the manifest: major, minor, revision (little endian, 2 bytes), build (little endian, 4 bytes). */
    public fun toBytes(): ByteArray {
        val out = ByteArray(BYTES)
        out[0] = major.toByte()
        out[1] = minor.toByte()
        out[AT_REVISION] = revision.toByte()
        out[AT_REVISION + 1] = (revision shr BYTE_BITS).toByte()
        for (i in 0 until BUILD_BYTES) out[AT_BUILD + i] = (build shr (BYTE_BITS * i)).toByte()
        return out
    }

    override fun toString(): String = "$major.$minor.$revision.$build"

    /** Reading and writing a version. */
    public companion object {
        /** The version 0.0.0.0, which is also "no minimum" in a manifest. */
        public val ZERO: Version = Version(0, 0, 0, 0)

        /** The version in 8 bytes of [bytes] from [offset]; [IllegalArgumentException] when fewer than 8 remain. */
        public fun fromBytes(
            bytes: ByteArray,
            offset: Int = 0,
        ): Version {
            require(offset >= 0 && offset + BYTES <= bytes.size) { "a version needs 8 bytes" }

            fun u(i: Int): Int = bytes[offset + i].toInt() and U8
            var build = 0L
            for (i in BUILD_BYTES - 1 downTo 0) build = (build shl BYTE_BITS) or u(AT_BUILD + i).toLong()
            return Version(u(0), u(1), u(AT_REVISION) or (u(AT_REVISION + 1) shl BYTE_BITS), build)
        }

        /** Reads "major.minor.revision.build"; [IllegalArgumentException] for anything else. */
        public fun parse(text: String): Version {
            val parts = text.split('.')
            require(parts.size == FIELDS) { "a version has four numbers: $text" }
            val n = parts.map { requireNotNull(it.toLongOrNull()) { "not a number in $text" } }
            require(n[0] in 0..MAX_U8 && n[1] in 0..MAX_U8 && n[AT_REVISION] in 0..MAX_U16) {
                "a field of $text is out of range"
            }
            return Version(n[0].toInt(), n[1].toInt(), n[AT_REVISION].toInt(), n[AT_REVISION + 1])
        }
    }
}
