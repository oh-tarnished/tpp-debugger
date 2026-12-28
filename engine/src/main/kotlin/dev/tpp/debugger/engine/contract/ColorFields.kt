package dev.tpp.debugger.engine.contract

import com.google.protobuf.Descriptors.FieldDescriptor

private const val HUE = "hue_degrees"
private const val SATURATION = "saturation_percent"
private const val BRIGHTNESS = "brightness_percent"
private val STARTS = mapOf(HUE to "0", SATURATION to "100", BRIGHTNESS to "50")

/**
 * The three numbers of a color in a request, found by their names, so that a person can choose the color with sliders.
 *
 * @property hue the place on the color wheel, in degrees
 * @property saturation how strong the color is, in percent
 * @property brightness how bright it is, in percent
 */
class ColorFields(
    val hue: Field,
    val saturation: Field,
    val brightness: Field,
) {
    /** The paths of the three. */
    val paths: Set<String> = setOf(hue.path, saturation.path, brightness.path)
}

/** The color in this message, or null when it has none: three numbers side by side with the names of a color. */
fun Shape.colorFields(): ColorFields? {
    val hue = fields.firstOrNull { it.name == HUE && it.type == FieldType.NUMBER } ?: return null

    fun beside(name: String) = fields.firstOrNull { it.path == hue.path.removeSuffix(HUE) + name && it.type == FieldType.NUMBER }
    return ColorFields(hue, beside(SATURATION) ?: return null, beside(BRIGHTNESS) ?: return null)
}

/** What a form starts with for a number of a color: one that can be seen. Null for every other field. */
internal fun colorStart(field: FieldDescriptor): String? =
    STARTS[field.name]?.takeIf { STARTS.keys.all { field.containingType.findFieldByName(it) != null } }

/** The call that says which color the device shows now, or null when the contract has none. A method named Get changes nothing (AIP-131). */
fun Contract.colorReader(): Entry? = calls.firstOrNull { it.name.startsWith("Get") && it.request.colorFields() == null && it.reply.colorFields() != null }

/** The color in this answer as texts for the form of [into], by path, or null when the device shows none. */
fun Decoded.colorFor(
    from: ColorFields,
    into: ColorFields,
): Map<String, String>? {
    val said = fields.associate { field -> field.name to field.value.takeWhile(Char::isDigit) }.filterValues(String::isNotEmpty)
    if (from.paths.none(said::containsKey)) return null
    // Protobuf does not send a zero, so a number that is missing beside the others is one.
    return listOf(from.hue to into.hue, from.saturation to into.saturation, from.brightness to into.brightness).associate { (at, to) -> to.path to (said[at.path] ?: "0") }
}
