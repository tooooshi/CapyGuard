package com.sentinel.edge.decision

import android.content.SharedPreferences
import com.sentinel.edge.common.AesGcmValueCipher
import com.sentinel.edge.common.EncryptedPrefsStore
import com.sentinel.edge.common.EncryptedSharedPreferencesWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class DecisionEncryptedPrefsStoreTest {

    private fun generateTestAesKey(): SecretKey {
        val gen = KeyGenerator.getInstance("AES")
        gen.init(256)
        return gen.generateKey()
    }

    @Test
    fun migratePlaintextPrefsIfNeeded_preservesCustomFilterDataAndClearsLegacy() {
        val legacy = InMemorySharedPreferences()
        legacy.edit()
            .putLong("install_timestamp_ms", 1700000000000L)
            .putLong("streak_reset_timestamp_ms", 1700000500000L)
            .putStringSet("custom_blocked_terms", mutableSetOf("badsite.com", "gamble"))
            .putStringSet("whitelisted_domains", mutableSetOf("wikipedia.org"))
            .putBoolean("guard_block_incognito", true)
            .putString("dns_upstream_provider", "quad9")
            .commit()

        val rawEncrypted = InMemorySharedPreferences()
        val key = generateTestAesKey()
        val cipher = AesGcmValueCipher { key }
        val encrypted = EncryptedSharedPreferencesWrapper(rawEncrypted, cipher)

        EncryptedPrefsStore.migratePlaintextPrefsIfNeeded(legacy, encrypted)

        assertEquals(1700000000000L, encrypted.getLong("install_timestamp_ms", 0L))
        assertEquals(1700000500000L, encrypted.getLong("streak_reset_timestamp_ms", 0L))
        assertEquals(setOf("badsite.com", "gamble"), encrypted.getStringSet("custom_blocked_terms", mutableSetOf()))
        assertEquals(setOf("wikipedia.org"), encrypted.getStringSet("whitelisted_domains", mutableSetOf()))
        assertTrue(encrypted.getBoolean("guard_block_incognito", false))
        assertEquals("quad9", encrypted.getString("dns_upstream_provider", ""))
        assertTrue(encrypted.getBoolean(EncryptedPrefsStore.MIGRATED_FLAG_KEY, false))

        assertNotEquals("quad9", rawEncrypted.getString("dns_upstream_provider", null))
        assertTrue(legacy.all.isEmpty())
    }

    @Test
    fun aesGcmValueCipher_handlesTamperedCiphertextGracefully() {
        val key1 = generateTestAesKey()
        val key2 = generateTestAesKey()
        val cipher = AesGcmValueCipher { key1 }
        val otherCipher = AesGcmValueCipher { key2 }
        val encrypted = cipher.encryptString("s:test")
        assertNull(otherCipher.decryptString(encrypted))

        val truncated20 = java.util.Base64.getEncoder().encodeToString(ByteArray(20) { it.toByte() })
        assertNull(cipher.decryptString(truncated20))
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = key != null && data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
                if (key != null) pending[key] = values?.toSet()
                return this
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = null
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                clearAll = true
                return this
            }
            override fun commit(): Boolean {
                if (clearAll) data.clear()
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }
}
