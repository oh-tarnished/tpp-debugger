package dev.tpp.debugger.engine.contract

/** Why the files of a contract cannot be used, in one plain sentence for a person. */
class ContractProblem(
    message: String,
) : Exception(message)

/** Stops the reading of a contract with [why]. */
internal fun refuse(why: String): Nothing = throw ContractProblem(why)

/** [text] on one line without control characters or marks that turn the reading direction, and not longer than [most]. */
fun tidy(
    text: String,
    most: Int,
): String {
    val plain = text.map { if (it.isWhitespace()) ' ' else it }.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
    return plain.joinToString("").trim().let { if (it.length > most) it.take(most - 1) + "…" else it }
}
