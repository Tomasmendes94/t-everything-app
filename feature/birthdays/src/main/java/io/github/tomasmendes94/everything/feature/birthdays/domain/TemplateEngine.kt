package io.github.tomasmendes94.everything.feature.birthdays.domain

/**
 * Fills {firstName}, {name} and {age} in a message template (placeholders are case-insensitive).
 *
 * Unknown-age rule: when the age is unknown, every sentence containing {age} is removed.
 * A sentence ends at . ! ? or a line break. If nothing is left, [FALLBACK_TEMPLATE] is used.
 */
object TemplateEngine {
    const val DEFAULT_TEMPLATE =
        "Happy birthday, {firstName}! 🎉 Can't believe you're {age} already. Hope you have an amazing day!"
    const val FALLBACK_TEMPLATE = "Happy birthday, {firstName}!"

    const val AGE_RULE_EXPLANATION =
        "If the birth year is unknown, any sentence containing {age} is left out " +
            "(a sentence ends with . ! ? or a line break). If nothing remains, " +
            "\"$FALLBACK_TEMPLATE\" is used."

    private val PLACEHOLDER = Regex("""\{(firstName|name|age)\}""", RegexOption.IGNORE_CASE)
    private val AGE = Regex("""\{age\}""", RegexOption.IGNORE_CASE)
    private val SENTENCE = Regex("""[^.!?]*[.!?]+\s*|[^.!?]+$""")

    fun render(template: String, name: String, firstName: String?, age: Int?): String {
        val first = firstName?.trim()?.takeIf { it.isNotEmpty() }
            ?: name.trim().substringBefore(' ').ifEmpty { name.trim() }
        val body = (if (age == null) dropSentencesWithAge(template) else template)
            .ifBlank { FALLBACK_TEMPLATE }
        return PLACEHOLDER.replace(body) { m ->
            when (m.groupValues[1].lowercase()) {
                "firstname" -> first
                "name" -> name.trim()
                else -> age?.toString().orEmpty()
            }
        }
    }

    internal fun dropSentencesWithAge(template: String): String =
        template.lines()
            .mapNotNull { line ->
                if (!AGE.containsMatchIn(line)) return@mapNotNull line
                SENTENCE.findAll(line)
                    .map { it.value }
                    .filterNot { AGE.containsMatchIn(it) }
                    .joinToString("")
                    .trimEnd()
                    .ifBlank { null } // a line that only held the {age} sentence disappears
            }
            .joinToString("\n")
            .trim()
}
