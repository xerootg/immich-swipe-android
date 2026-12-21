package com.minos2020.immichswipe.data.oauth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceUtilTest {

    @Test
    fun `code challenge matches RFC 7636 test vector (S256)`() {
        // Vecteur officiel de l'Appendice B de la RFC 7636
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"

        assertEquals(expectedChallenge, PkceUtil.codeChallengeS256(verifier))
    }

    @Test
    fun `code verifier is base64url without padding`() {
        val verifier = PkceUtil.randomCodeVerifier()

        // 42 octets => 56 caractères base64url sans padding (43-128 requis par la RFC 7636)
        assertEquals(56, verifier.length)
        assertTrue(verifier.none { it == '=' })
        assertTrue(verifier.all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test
    fun `state is 32 alphanumeric characters`() {
        val state = PkceUtil.randomState()

        assertEquals(32, state.length)
        assertTrue(state.all { it.isLetterOrDigit() })
    }

    @Test
    fun `random values are not reused`() {
        val v1 = PkceUtil.randomCodeVerifier()
        val v2 = PkceUtil.randomCodeVerifier()
        val s1 = PkceUtil.randomState()
        val s2 = PkceUtil.randomState()

        assertTrue(v1 != v2)
        assertTrue(s1 != s2)
    }
}
