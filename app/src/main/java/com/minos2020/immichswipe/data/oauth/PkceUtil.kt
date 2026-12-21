package com.minos2020.immichswipe.data.oauth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Génération du state et de la paire PKCE (verifier / challenge S256) pour le
 * flow OAuth d'Immich. Reproduit exactement le comportement de l'app mobile
 * officielle Immich :
 *  - state          : 32 caractères alphanumériques aléatoires
 *  - code verifier  : 42 octets aléatoires encodés en base64url (soit 56 caractères,
 *                     dans l'intervalle 43-128 imposé par la RFC 7636)
 *  - code challenge : base64url( SHA-256( verifier ) ), sans padding
 */
object PkceUtil {

    private const val STATE_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    private const val STATE_LENGTH = 32
    private const val VERIFIER_BYTE_COUNT = 42

    private val secureRandom = SecureRandom()

    /**
     * Valeur de state aléatoire envoyée au serveur puis retournée par le fournisseur
     * OAuth pour se prémunir contre les attaques CSRF.
     */
    fun randomState(): String {
        val sb = StringBuilder(STATE_LENGTH)
        repeat(STATE_LENGTH) {
            sb.append(STATE_CHARS[secureRandom.nextInt(STATE_CHARS.length)])
        }
        return sb.toString()
    }

    /**
     * Code verifier PKCE aléatoire, encodé en base64url sans padding.
     */
    fun randomCodeVerifier(): String {
        val bytes = ByteArray(VERIFIER_BYTE_COUNT)
        secureRandom.nextBytes(bytes)
        return base64Url(bytes)
    }

    /**
     * Code challenge PKCE S256 : base64url( SHA-256( verifier ) ).
     */
    fun codeChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64Url(digest)
    }

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
