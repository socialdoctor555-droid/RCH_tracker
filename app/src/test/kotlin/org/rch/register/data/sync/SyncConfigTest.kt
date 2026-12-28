package org.rch.register.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConfigTest {

    @Test
    fun configuredRequiresHttpsUrlAndKey() {
        val valid = SyncConfig("https://example.supabase.co/", "sb_publishable_test", enabled = true)
        assertTrue(valid.isConfigured)
        assertEquals("https://example.supabase.co/auth/v1", valid.authBaseUrl)
        assertEquals("https://example.supabase.co/rest/v1", valid.restBaseUrl)
        assertEquals("https://example.supabase.co/storage/v1", valid.storageBaseUrl)

        assertFalse(SyncConfig("http://example.supabase.co", "sb_publishable_test", enabled = true).isConfigured)
        assertFalse(SyncConfig("https://example.supabase.co", "", enabled = true).isConfigured)
        assertFalse(SyncConfig("", "sb_publishable_test", enabled = true).isConfigured)
    }
}
