package io.github.tomasmendes94.everything.feature.passwords.generator

import java.security.SecureRandom

/** What a new password is made of. */
data class PasswordRules(
    val length: Int = 20,
    val upperCase: Boolean = true,
    val lowerCase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    /** Leaves out characters that are easily taken for one another when typed over. */
    val noLookAlikes: Boolean = false,
) {
    init {
        require(length in 8..64) { "A password has 8 to 64 characters" }
        require(upperCase || lowerCase || digits || symbols) { "A password needs some kind of character" }
    }
}

object PasswordGenerator {

    private val random = SecureRandom()

    fun generate(rules: PasswordRules = PasswordRules()): String {
        val kinds = kinds(rules)
        val all = kinds.joinToString("")
        // Drawing the whole password again until it has every kind keeps all passwords that do equally likely.
        // Putting one of each in first would not.
        while (true) {
            val password = String(CharArray(rules.length) { all[random.nextInt(all.length)] })
            if (kinds.all { kind -> password.any { it in kind } }) return password
        }
    }

    /** The characters of each chosen kind. */
    fun kinds(rules: PasswordRules): List<String> = listOfNotNull(
        "ABCDEFGHIJKLMNOPQRSTUVWXYZ".takeIf { rules.upperCase },
        "abcdefghijklmnopqrstuvwxyz".takeIf { rules.lowerCase },
        "0123456789".takeIf { rules.digits },
        "!@#$%^&*()-_=+[]{};:,.?/".takeIf { rules.symbols },
    ).map { kind -> if (rules.noLookAlikes) kind.filterNot { it in LOOK_ALIKES } else kind }

    private const val LOOK_ALIKES = "Il1O0o"
}
