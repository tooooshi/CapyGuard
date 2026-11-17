package com.sentinel.edge.policy

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class EncryptedPrefsStoreTest {

    private fun generateTestAesKey(): SecretKey {
        val gen = KeyGenerator.getInstance("AES")
        gen.init(256)
        return gen.generateKey()
    }

    @Test
    fun aesGcmValueCipher_roundTripUniqueIvsAndTamperRejection() {
        val key1 = generateTestAesKey()
        val key2 = generateTestAesKey()
        val cipher1 = AesGcmValueCipher { key1 }
        val cipher2 = AesGcmValueCipher { key2 }

        val encA = cipher1.encryptString("s:super-secret-token")
        val encB = cipher1.encryptString("s:super-secret-token")
        assertNotEquals("Each encryption must use a fresh random 12-byte IV", encA, encB)
        assertEquals("s:super-secret-token", cipher1.decryptString(encA))
        assertEquals("s:super-secret-token", cipher1.decryptString(encB))

        // Wrong key / AEADBadTagException must return null gracefully
        assertNull(cipher2.decryptString(encA))

        // Corrupted Base64 / tampered payload must return null gracefully
        assertNull(cipher1.decryptString("not-valid-base64!!!"))
        assertNull(cipher1.decryptString(encA.dropLast(4) + "AAAA"))

        // Truncated 20-byte payload (< 12-byte IV + 16-byte GCM tag) must return null without ProviderException
        val truncated20 = java.util.Base64.getEncoder().encodeToString(ByteArray(20) { it.toByte() })
        assertNull(cipher1.decryptString(truncated20))
    }

    @Test
    fun migratePlaintextPrefsIfNeeded_preservesSecretsAndWipesLegacyPlaintext() {
        val legacy = InMemorySharedPreferences()
        legacy.edit()
            .putString("partner_passcode_hash", "deadbeef")
            .putString("partner_passcode_salt", "cafebabe")
            .putBoolean("is_accountability_armed", true)
            .putString("partner_remote_secret", "my-shared-secret-1234")
            .putInt("failed_attempts", 2)
            .putLong("lockout_until_timestamp", 999999L)
            .commit()

        val rawEncrypted = InMemorySharedPreferences()
        val key = generateTestAesKey()
        val cipher = AesGcmValueCipher { key }
        val encrypted = EncryptedSharedPreferencesWrapper(rawEncrypted, cipher)

        EncryptedPrefsStore.migratePlaintextPrefsIfNeeded(legacy, encrypted)

        assertEquals("deadbeef", encrypted.getString("partner_passcode_hash", null))
        assertEquals("cafebabe", encrypted.getString("partner_passcode_salt", null))
        assertTrue(encrypted.getBoolean("is_accountability_armed", false))
        assertEquals("my-shared-secret-1234", encrypted.getString("partner_remote_secret", null))
        assertEquals(2, encrypted.getInt("failed_attempts", 0))
        assertEquals(999999L, encrypted.getLong("lockout_until_timestamp", 0L))
        assertTrue(encrypted.getBoolean(EncryptedPrefsStore.MIGRATED_FLAG_KEY, false))

        // Underlying storage must not contain plaintext secret
        val rawSecret = rawEncrypted.getString("partner_remote_secret", null)
        assertNotEquals("my-shared-secret-1234", rawSecret)

        // Legacy plaintext must be cleared
        assertTrue(legacy.all.isEmpty())
    }

    @Test
    fun encryptedWrapper_returnsDefaultsOnCorruptedValues() {
        val raw = InMemorySharedPreferences()
        raw.edit().putString("webhook_url", "corrupted-ciphertext").commit()
        val wrapper = EncryptedSharedPreferencesWrapper(raw, AesGcmValueCipher { generateTestAesKey() })

        assertEquals("default-url", wrapper.getString("webhook_url", "default-url"))
        assertFalse(wrapper.getBoolean("webhook_enabled", false))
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
