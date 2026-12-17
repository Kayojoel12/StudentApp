
package com.example.studentapp.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PasswordHasher {

    private const val ITERATIONS = 210_000
    private const val KEY_LENGTH = 256
    private const val SALT_LENGTH = 16

    fun hash(password: String): String {
        val salt = ByteArray(SALT_LENGTH)
        SecureRandom().nextBytes(salt)

        val spec = PBEKeySpec(
            password.toCharArray(),
            salt,
            ITERATIONS,
            KEY_LENGTH
        )

        val hash = SecretKeyFactory
            .getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded

        spec.clearPassword()

        return listOf(
            "PBKDF2",
            ITERATIONS.toString(),
            Base64.encodeToString(salt, Base64.NO_WRAP),
            Base64.encodeToString(hash, Base64.NO_WRAP)
        ).joinToString("$")
    }

    fun verify(password: String, storedHash: String): Boolean {
        return try {
            val parts = storedHash.split("$")

            if (parts.size != 4 || parts[0] != "PBKDF2") {
                return false
            }

            val iterations = parts[1].toInt()
            if (iterations !in 100_000..1_000_000) return false

            val salt = Base64.decode(parts[2], Base64.NO_WRAP)
            val expectedHash = Base64.decode(parts[3], Base64.NO_WRAP)

            if (salt.size != SALT_LENGTH || expectedHash.size != KEY_LENGTH / 8) {
                return false
            }

            val spec = PBEKeySpec(
                password.toCharArray(),
                salt,
                iterations,
                KEY_LENGTH
            )

            val actualHash = SecretKeyFactory
                .getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded

            spec.clearPassword()

            java.security.MessageDigest.isEqual(
                expectedHash,
                actualHash
            )
        } catch (e: Exception) {
            false
        }
    }
}
