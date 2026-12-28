package io.github.tomasmendes94.everything.feature.passwords.backup

import app.keemobile.kotpass.cryptography.format.KdfProvider
import app.keemobile.kotpass.database.header.KdfParameters
import app.keemobile.kotpass.database.header.DatabaseHeader
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.security.SecureRandom

/** kotpass has its own Argon2; Bouncy Castle says whether it is right. */
class Argon2Test {

    @Test
    fun argon2idAgreesWithBouncyCastle() {
        val random = SecureRandom()
        // Kotlin keeps the provider internal; to the JVM it is public.
        val provider = Class.forName("app.keemobile.kotpass.cryptography.format.BaseKdfProvider")
            .getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null) as KdfProvider
        for ((memoryKib, passes, lanes) in listOf(Triple(64 * 1024, 3, 2), Triple(1024, 1, 1), Triple(4096, 2, 4))) {
            val key = ByteArray(32).also(random::nextBytes)
            val random32 = DatabaseHeader.Ver4x.create().kdfParameters as KdfParameters.Argon2
            val parameters = random32.copy(
                variant = KdfParameters.Argon2.Variant.Argon2id,
                parallelism = lanes.toUInt(),
                memory = (memoryKib * 1024L).toULong(),
                iterations = passes.toULong(),
                version = 0x13u,
            )
            // The salt's type is from a library that only kotpass compiles against.
            val boxed = KdfParameters.Argon2::class.java.getMethod("getSalt").invoke(parameters)!!
            val salt = boxed.javaClass.getMethod("toByteArray").invoke(boxed) as ByteArray
            val kotpass = provider.transformKey(parameters, key)
            val castle = ByteArray(32)
            Argon2BytesGenerator().apply {
                init(
                    Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
                        .withSalt(salt).withMemoryAsKB(memoryKib).withIterations(passes).withParallelism(lanes).build(),
                )
            }.generateBytes(key, castle)
            assertArrayEquals(castle, kotpass)
        }
    }
}
