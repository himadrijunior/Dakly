package cfd.invokeil.mail.core.security

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Credential store: device keys / imported API keys, encrypted at rest with
 * Tink AEAD (AES256-GCM) whose keyset master key lives in Android Keystore.
 * Nothing ever lands in plain SharedPreferences or EncryptedSharedPreferences.
 * (Plan §11: "credentials in Tink AEAD + Android Keystore".)
 */
@Singleton
class SecretStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var aead: Aead? = null
    private val lock = Any()

    private fun ae(): Aead {
        synchronized(lock) {
            aead?.let { return it }
            return try {
                AeadConfig.register()
                val handle = AndroidKeysetManager.Builder()
                    .withSharedPref(context, "dakly_keyset", "dakly_keyset_prefs")
                    .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                    .withMasterKeyUri("android-keystore://dakly_master_key")
                    .build()
                    .keysetHandle
                val a = handle.getPrimitive(Aead::class.java)
                aead = a
                a
            } catch (e: Throwable) {
                // Tink must never silently break sign-in; surface loudly.
                // Throwable (not just GeneralSecurityException/IOException): AndroidKeyStore
                // failures surface as ProviderException and other RuntimeExceptions on real devices.
                throw IllegalStateException("Secret store init failed: ${e.message}", e)
            }
        }
    }

    fun put(accountKey: String, alias: String, secret: String) {
        val ciphertext = ae().encrypt(secret.toByteArray(Charsets.UTF_8), alias.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences("dakly_secrets", Context.MODE_PRIVATE)
            .edit()
            .putString("$accountKey/$alias", android.util.Base64.encodeToString(ciphertext, android.util.Base64.NO_WRAP))
            .apply()
    }

    fun get(accountKey: String, alias: String): String? {
        val stored = context.getSharedPreferences("dakly_secrets", Context.MODE_PRIVATE)
            .getString("$accountKey/$alias", null) ?: return null
        return try {
            val ct = android.util.Base64.decode(stored, android.util.Base64.NO_WRAP)
            String(ae().decrypt(ct, alias.toByteArray(Charsets.UTF_8)), Charsets.UTF_8)
        } catch (t: Throwable) {
            // Init failure (IllegalStateException/ProviderException) or bad ciphertext:
            // unreadable secret must degrade to "no secret", never crash the process.
            null
        }
    }

    fun remove(accountKey: String, alias: String) {
        context.getSharedPreferences("dakly_secrets", Context.MODE_PRIVATE)
            .edit().remove("$accountKey/$alias").apply()
    }

    fun removeAll(accountKey: String) {
        val prefs = context.getSharedPreferences("dakly_secrets", Context.MODE_PRIVATE)
        val it = prefs.all.keys.filter { it.startsWith("$accountKey/") }
        prefs.edit().apply {
            it.forEach { k -> remove(k) }
        }.apply()
    }
}
