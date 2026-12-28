package dev.tpp.debugger.engine.contract

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val DEEPEST = 32
private const val LONGEST_NAME = 400
private const val LONGEST_DOC = 600
private const val LONGEST_REASON = 120

/** One object of the file with the numbers. Every read checks what is there, and a problem says [where] it is. */
internal class JsonNode(
    private val value: JsonObject,
    private val where: String,
) {
    /** The name at [key]: a text that is not empty and has no spaces. */
    fun name(key: String): String {
        val text = text(key)
        if (text.isEmpty() || text.length > LONGEST_NAME || text.any { !it.isLetterOrDigit() && it !in "._" }) refuse("\"$key\" is not a name in $where.")
        return text
    }

    /** The sentence at [key], ready to show. */
    fun sentence(key: String): String = tidy(text(key), LONGEST_DOC)

    /** The number at [key], which must be in [range]. */
    fun number(
        key: String,
        range: LongRange,
    ): Long {
        val number = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull() ?: refuse("\"$key\" is not a whole number in $where.")
        if (number !in range) refuse("\"$key\" is $number in $where. It can be ${range.first} to ${range.last}.")
        return number
    }

    /** The yes or no at [key]. */
    fun flag(key: String): Boolean = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull() ?: refuse("\"$key\" is not true or false in $where.")

    /** The object at [key]. */
    fun node(key: String): JsonNode = JsonNode(get(key) as? JsonObject ?: refuse("\"$key\" is not an object in $where."), "\"$key\" of $where")

    /** The objects at [key], at most [most]; [each] names one of them in a problem. */
    fun nodes(
        key: String,
        most: Int,
        each: String,
    ): List<JsonNode> =
        list(key, most).mapIndexed { at, element ->
            JsonNode(element as? JsonObject ?: refuse("\"$key\" holds something else than objects in $where."), "$each ${at + 1}")
        }

    /** The texts at [key], at most [most]. */
    fun texts(
        key: String,
        most: Int,
    ): List<String> = list(key, most).map { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content ?: refuse("\"$key\" holds something else than texts in $where.") }

    /** Whether there is something at [key]. */
    fun has(key: String): Boolean = key in value

    private fun text(key: String): String = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: refuse("\"$key\" is not a text in $where.")

    private fun list(
        key: String,
        most: Int,
    ): List<JsonElement> {
        val list = get(key) as? JsonArray ?: refuse("\"$key\" is not a list in $where.")
        if (list.size > most) refuse("\"$key\" has ${list.size} parts in $where. The app reads at most $most.")
        return list
    }

    private fun get(key: String): JsonElement = value[key] ?: refuse("\"$key\" is missing in $where. Is this the .link.json of protoc-gen-link?")

    /** Reads the whole file. */
    companion object {
        /** The object that [text] holds. */
        fun parse(text: String): JsonNode {
            // The parser goes one call deeper for each bracket, so a file of brackets alone would end the app.
            if (depthOf(text) > DEEPEST) refuse("The .link.json has too many brackets inside each other.")
            val element =
                try {
                    Json.parseToJsonElement(text)
                } catch (broken: SerializationException) {
                    refuse("The .link.json is not valid JSON: ${tidy(broken.message.orEmpty().lineSequence().first(), LONGEST_REASON)}")
                }
            return JsonNode(element as? JsonObject ?: refuse("The .link.json does not hold an object."), "the .link.json")
        }

        private fun depthOf(text: String): Int {
            var depth = 0
            var deepest = 0
            var quoted = false
            var skip = false
            for (one in text) {
                when {
                    skip -> skip = false
                    quoted && one == '\\' -> skip = true
                    one == '"' -> quoted = !quoted
                    quoted -> Unit
                    one == '{' || one == '[' -> deepest = maxOf(deepest, ++depth)
                    one == '}' || one == ']' -> depth--
                }
            }
            return deepest
        }
    }
}
