package org.rch.register.data.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.GeneralSecurityException

class TeamE2eeCryptoTest {

    @Test
    fun roundTripBytesAndStringWithMatchingTeamKeyAndAad() {
        val teamId = "11111111-2222-3333-4444-555555555555"
        val key1 = TeamE2eeCrypto.deriveTeamKey("SubCentre#2026".toCharArray(), teamId)
        val key2 = TeamE2eeCrypto.deriveTeamKey("SubCentre#2026".toCharArray(), teamId.uppercase())
        assertArrayEquals(key1, key2)
        assertEquals(TeamE2eeCrypto.keyFingerprint(key1), TeamE2eeCrypto.keyFingerprint(key2))

        val plainBytes = byteArrayOf(1, 2, 3, 4, 5, 42, 99, 127)
        val aad = "$teamId:pw-uuid:photo.enc"
        val enc1 = TeamE2eeCrypto.encryptBytes(plainBytes, key1, aad)
        val enc2 = TeamE2eeCrypto.encryptBytes(plainBytes, key1, aad)
        // Random IV ensures identical plaintext produces distinct ciphertexts.
        assertNotEquals(enc1.toList(), enc2.toList())
        assertArrayEquals(plainBytes, TeamE2eeCrypto.decryptBytes(enc1, key2, aad))

        val encStr = TeamE2eeCrypto.encryptString("SAMPLE-ID-TEXT", key1, "$teamId:pw-uuid:aadhaar")
        assertTrue(TeamE2eeCrypto.isEncryptedString(encStr))
        assertEquals("SAMPLE-ID-TEXT", TeamE2eeCrypto.decryptString(encStr, key2, "$teamId:pw-uuid:aadhaar"))
    }

    @Test
    fun wrongKeyOrMismatchedAadFailsAuthentication() {
        val teamId = "11111111-2222-3333-4444-555555555555"
        val key = TeamE2eeCrypto.deriveTeamKey("SubCentre#2026".toCharArray(), teamId)
        val wrongKey = TeamE2eeCrypto.deriveTeamKey("WrongPass#9999".toCharArray(), teamId)
        val enc = TeamE2eeCrypto.encryptBytes("secret-photo".toByteArray(), key, "aad-1")

        try {
            TeamE2eeCrypto.decryptBytes(enc, wrongKey, "aad-1")
            fail("Expected decryption with wrong key to fail")
        } catch (_: GeneralSecurityException) {
            // Expected
        }

        try {
            TeamE2eeCrypto.decryptBytes(enc, key, "aad-2")
            fail("Expected decryption with swapped AAD to fail")
        } catch (_: GeneralSecurityException) {
            // Expected
        }
    }
}
