package io.github.tomasmendes94.everything.core.vault

import java.math.BigInteger
import java.security.MessageDigest

/**
 * The code on the recovery sheet: 160 random bits, written as 32 characters and 4 more that tell a typing mistake from a wrong code.
 * Make one with [random], let the owner write it down, and only then give it to the [Vault]: until that is done the old one still works.
 */
class RecoveryCode private constructor(internal val bytes: ByteArray) {
    /** Such as "7K3M-…", nine groups of four. */
    val text: String get() = (digits(BigInteger(1, bytes), CODE) + check(bytes)).chunked(4).joinToString("-")

    override fun toString() = "RecoveryCode"

    companion object {
        // Crockford's base32: no I, L, O and U.
        private const val DIGITS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val SIZE = 20
        private const val CODE = 32
        private const val CHECK = 4

        fun random() = RecoveryCode(randomBytes(SIZE))

        /** Null when there is a typing mistake in it. */
        fun read(typed: String): RecoveryCode? {
            val text = typed.uppercase().filterNot { it.isWhitespace() || it == '-' }.replace('O', '0').replace('I', '1').replace('L', '1')
            if (text.length != CODE + CHECK || text.any { it !in DIGITS }) return null
            val number = text.take(CODE).fold(BigInteger.ZERO) { sum, digit -> sum.shiftLeft(5).or(DIGITS.indexOf(digit).toBigInteger()) }
            // BigInteger adds or leaves out zeros in front.
            val bytes = number.toByteArray().let { ByteArray(SIZE) + it }.takeLast(SIZE).toByteArray()
            return RecoveryCode(bytes).takeIf { check(bytes) == text.drop(CODE) }
        }

        /** 20 bits of a hash. It gives nothing away, because the code itself cannot be guessed. */
        private fun check(bytes: ByteArray) = digits(BigInteger(1, MessageDigest.getInstance("SHA-256").digest(bytes)), CHECK)

        /** The last [count] digits of [number]. */
        private fun digits(number: BigInteger, count: Int) =
            (count - 1 downTo 0).map { DIGITS[number.shiftRight(5 * it).toInt() and 31] }.joinToString("")
    }
}
