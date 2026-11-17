package com.sentinel.edge.decision

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import org.json.JSONArray
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Pure-JVM testable AES-256-GCM cipher for SharedPreferences values.
 * Prepends a 12-byte random IV to the ciphertext and encodes as Base64.
 */
internal class AesGcmValueCipher(
    private val keyProvider: () -> SecretKey
) {
    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH_BYTES = 12
        private const val TAG_LENGTH_BITS = 128
        private const val TAG_LENGTH_BYTES = TAG_LENGTH_BITS / 8
    }

    private val secureRandom = SecureRandom()

    fun encryptString(plaintext: String): String {
        val iv = ByteArray(IV_LENGTH_BYTES).apply { secureRandom.nextBytes(this) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return Base64.getEncoder().encodeToString(combined)
    }

    fun decryptString(encoded: String): String? {
        return try {
            val combined = Base64.getDecoder().decode(encoded)
            if (combined.size < IV_LENGTH_BYTES + TAG_LENGTH_BYTES) return null
            val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
            val ciphertext = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
            val plaintext = cipher.doFinal(ciphertext)
            String(plaintext, Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: ProviderException) {
            null
        }
    }
}

/**
 * SharedPreferences wrapper encrypting all values with AES-256-GCM.
 * Gracefully returns caller defaults on decryption failure (e.g. AEADBadTagException after backup restore).
 */
internal class EncryptedSharedPreferencesWrapper(
    private val delegate: SharedPreferences,
    private val cipher: AesGcmValueCipher
) : SharedPreferences {

    companion object {
        private const val PREFIX_STRING = "s:"
        private const val PREFIX_BOOLEAN = "b:"
        private const val PREFIX_INT = "i:"
        private const val PREFIX_LONG = "l:"
        private const val PREFIX_FLOAT = "f:"
        private const val PREFIX_STRING_SET = "a:"
    }

    override fun getAll(): MutableMap<String, *> {
        val result = mutableMapOf<String, Any?>()
        for ((key, raw) in delegate.all) {
            val encoded = raw as? String ?: continue
            val decrypted = cipher.decryptString(encoded) ?: continue
            when {
                decrypted.startsWith(PREFIX_STRING) ->
                    result[key] = decrypted.substring(PREFIX_STRING.length)
                decrypted.startsWith(PREFIX_BOOLEAN) ->
                    result[key] = decrypted.substring(PREFIX_BOOLEAN.length).toBooleanStrictOrNull()
                decrypted.startsWith(PREFIX_INT) ->
                    result[key] = decrypted.substring(PREFIX_INT.length).toIntOrNull()
                decrypted.startsWith(PREFIX_LONG) ->
                    result[key] = decrypted.substring(PREFIX_LONG.length).toLongOrNull()
                decrypted.startsWith(PREFIX_FLOAT) ->
                    result[key] = decrypted.substring(PREFIX_FLOAT.length).toFloatOrNull()
                decrypted.startsWith(PREFIX_STRING_SET) ->
                    result[key] = decodeStringSet(decrypted.substring(PREFIX_STRING_SET.length))
            }
        }
        return result
    }

    override fun getString(key: String?, defValue: String?): String? {
        if (key == null) return defValue
        val encoded = delegate.getString(key, null) ?: return defValue
        val decrypted = cipher.decryptString(encoded) ?: return defValue
        return if (decrypted.startsWith(PREFIX_STRING)) {
            decrypted.substring(PREFIX_STRING.length)
        } else {
            defValue
        }
    }

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
        if (key == null) return defValues
        val encoded = delegate.getString(key, null) ?: return defValues
        val decrypted = cipher.decryptString(encoded) ?: return defValues
        if (!decrypted.startsWith(PREFIX_STRING_SET)) return defValues
        return decodeStringSet(decrypted.substring(PREFIX_STRING_SET.length)) ?: defValues
    }

    override fun getInt(key: String?, defValue: Int): Int {
        if (key == null) return defValue
        val encoded = delegate.getString(key, null) ?: return defValue
        val decrypted = cipher.decryptString(encoded) ?: return defValue
        return if (decrypted.startsWith(PREFIX_INT)) {
            decrypted.substring(PREFIX_INT.length).toIntOrNull() ?: defValue
        } else {
            defValue
        }
    }

    override fun getLong(key: String?, defValue: Long): Long {
        if (key == null) return defValue
        val encoded = delegate.getString(key, null) ?: return defValue
        val decrypted = cipher.decryptString(encoded) ?: return defValue
        return if (decrypted.startsWith(PREFIX_LONG)) {
            decrypted.substring(PREFIX_LONG.length).toLongOrNull() ?: defValue
        } else {
            defValue
        }
    }

    override fun getFloat(key: String?, defValue: Float): Float {
        if (key == null) return defValue
        val encoded = delegate.getString(key, null) ?: return defValue
        val decrypted = cipher.decryptString(encoded) ?: return defValue
        return if (decrypted.startsWith(PREFIX_FLOAT)) {
            decrypted.substring(PREFIX_FLOAT.length).toFloatOrNull() ?: defValue
        } else {
            defValue
        }
    }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean {
        if (key == null) return defValue
        val encoded = delegate.getString(key, null) ?: return defValue
        val decrypted = cipher.decryptString(encoded) ?: return defValue
        return if (decrypted.startsWith(PREFIX_BOOLEAN)) {
            decrypted.substring(PREFIX_BOOLEAN.length).toBooleanStrictOrNull() ?: defValue
        } else {
            defValue
        }
    }

    override fun contains(key: String?): Boolean = key != null && delegate.contains(key)

    override fun edit(): SharedPreferences.Editor = EncryptedEditor(delegate.edit(), cipher)

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
        if (listener != null) {
            delegate.registerOnSharedPreferenceChangeListener(listener)
        }
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
        if (listener != null) {
            delegate.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun decodeStringSet(json: String): MutableSet<String>? {
        return try {
            val arr = JSONArray(json)
            val set = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                set.add(arr.getString(i))
            }
            set
        } catch (_: Exception) {
            null
        }
    }

    private class EncryptedEditor(
        private val delegateEditor: SharedPreferences.Editor,
        private val cipher: AesGcmValueCipher
    ) : SharedPreferences.Editor {

        override fun putString(key: String?, value: String?): SharedPreferences.Editor {
            if (key != null) {
                if (value == null) {
                    delegateEditor.remove(key)
                } else {
                    delegateEditor.putString(key, cipher.encryptString(PREFIX_STRING + value))
                }
            }
            return this
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
            if (key != null) {
                if (values == null) {
                    delegateEditor.remove(key)
                } else {
                    val encodedSet = JSONArray(values.toList()).toString()
                    delegateEditor.putString(key, cipher.encryptString(PREFIX_STRING_SET + encodedSet))
                }
            }
            return this
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
            if (key != null) {
                delegateEditor.putString(key, cipher.encryptString(PREFIX_INT + value.toString()))
            }
            return this
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
            if (key != null) {
                delegateEditor.putString(key, cipher.encryptString(PREFIX_LONG + value.toString()))
            }
            return this
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
            if (key != null) {
                delegateEditor.putString(key, cipher.encryptString(PREFIX_FLOAT + value.toString()))
            }
            return this
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
            if (key != null) {
                delegateEditor.putString(key, cipher.encryptString(PREFIX_BOOLEAN + value.toString()))
            }
            return this
        }

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key != null) {
                delegateEditor.remove(key)
            }
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            delegateEditor.clear()
            return this
        }

        override fun commit(): Boolean = delegateEditor.commit()

        override fun apply() {
            delegateEditor.apply()
        }
    }
}

internal object EncryptedPrefsStore {
    private const val TAG = "EncryptedPrefsStore"
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "capyguard_prefs_aes_v1"
    internal const val MIGRATED_FLAG_KEY = "__capyguard_migrated_v1"

    fun openEncryptedPrefs(
        context: Context,
        legacyPrefsName: String,
        encryptedPrefsName: String
    ): SharedPreferences {
        val appContext = context.applicationContext
        val legacyPrefs = appContext.getSharedPreferences(legacyPrefsName, Context.MODE_PRIVATE)
        return try {
            val cipher = AesGcmValueCipher { getOrCreateSecretKey() }
            val rawEncrypted = appContext.getSharedPreferences(encryptedPrefsName, Context.MODE_PRIVATE)
            val encryptedPrefs = EncryptedSharedPreferencesWrapper(rawEncrypted, cipher)
            migratePlaintextPrefsIfNeeded(legacyPrefs, encryptedPrefs)
            encryptedPrefs
        } catch (e: Exception) {
            Log.w(TAG, "AndroidKeyStore unavailable, falling back to standard SharedPreferences", e)
            legacyPrefs
        }
    }

    internal fun migratePlaintextPrefsIfNeeded(
        legacyPrefs: SharedPreferences,
        encryptedPrefs: SharedPreferences
    ) {
        if (encryptedPrefs.getBoolean(MIGRATED_FLAG_KEY, false)) {
            return
        }
        val legacyEntries = legacyPrefs.all
        if (legacyEntries.isNotEmpty()) {
            val editor = encryptedPrefs.edit()
            for ((key, value) in legacyEntries) {
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> {
                        val strings = value.filterIsInstance<String>().toMutableSet()
                        editor.putStringSet(key, strings)
                    }
                }
            }
            val committed = editor.commit()
            if (committed) {
                legacyPrefs.edit().clear().commit()
            } else {
                return
            }
        }
        encryptedPrefs.edit().putBoolean(MIGRATED_FLAG_KEY, true).commit()
    }

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
