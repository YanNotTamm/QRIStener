package com.yannottamm.listener

import android.content.Context
import android.os.Build
import android.security.KeyPairGeneratorSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.security.auth.x500.X500Principal

object SecretCrypto {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val AES_KEY_ALIAS = "qristener_secret_aes_v1"
    private const val RSA_KEY_ALIAS = "qristener_secret_rsa_v2"
    private const val PREFIX_GCM = "v1:"
    private const val PREFIX_LEGACY_RSA = "v2:"
    private const val PREFIX_PLAIN_FALLBACK = "p0:"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128
    private const val KEYSTORE_PREFS = "yannottamm_listener_keystore"
    private const val KEY_WRAPPED_AES = "wrapped_aes_key"

    fun encrypt(ctx: Context, plaintext: String): String {
        val clean = plaintext.trim()
        if (clean.isEmpty()) return ""
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                encryptGcm(clean)
            } else {
                encryptLegacyApi21(ctx, clean)
            }
        } catch (_: Exception) {
            // Fallback for ancient OEM Lollipop Keystore quirks so the app never crashes
            PREFIX_PLAIN_FALLBACK + Base64.encodeToString(clean.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    fun decrypt(ctx: Context, stored: String): String {
        if (stored.isEmpty()) return ""
        return try {
            when {
                stored.startsWith(PREFIX_GCM) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                    decryptGcm(stored.removePrefix(PREFIX_GCM))
                }
                stored.startsWith(PREFIX_LEGACY_RSA) -> {
                    decryptLegacyApi21(ctx, stored.removePrefix(PREFIX_LEGACY_RSA))
                }
                stored.startsWith(PREFIX_PLAIN_FALLBACK) -> {
                    String(
                        Base64.decode(stored.removePrefix(PREFIX_PLAIN_FALLBACK), Base64.NO_WRAP),
                        Charsets.UTF_8
                    )
                }
                else -> {
                    // Legacy v1.0.0 unprefixed plaintext secret
                    stored
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun isEncryptedFormat(stored: String): Boolean =
        stored.isEmpty() || stored.startsWith(PREFIX_GCM) || stored.startsWith(PREFIX_LEGACY_RSA)

    private fun encryptGcm(plaintext: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            throw IllegalStateException("GCM Keystore requires API 23+")
        }
        val key = getOrCreateGcmKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return PREFIX_GCM + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptGcm(encoded: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return ""
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_LENGTH) return ""
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
        val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
        val key = getOrCreateGcmKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun getOrCreateGcmKey(): SecretKey {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            throw IllegalStateException("GCM Keystore requires API 23+")
        }
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(AES_KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            AES_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptLegacyApi21(ctx: Context, plaintext: String): String {
        val aesKey = getOrCreateLegacyAesKey(ctx)
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, javax.crypto.spec.IvParameterSpec(iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return PREFIX_LEGACY_RSA + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptLegacyApi21(ctx: Context, encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size <= 16) return ""
        val iv = combined.copyOfRange(0, 16)
        val ciphertext = combined.copyOfRange(16, combined.size)
        val aesKey = getOrCreateLegacyAesKey(ctx)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, aesKey, javax.crypto.spec.IvParameterSpec(iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    @Suppress("DEPRECATION")
    private fun getOrCreateLegacyAesKey(ctx: Context): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (!ks.containsAlias(RSA_KEY_ALIAS)) {
            val start = Calendar.getInstance()
            val end = Calendar.getInstance().apply { add(Calendar.YEAR, 25) }
            val spec = KeyPairGeneratorSpec.Builder(ctx)
                .setAlias(RSA_KEY_ALIAS)
                .setSubject(X500Principal("CN=$RSA_KEY_ALIAS"))
                .setSerialNumber(BigInteger.ONE)
                .setStartDate(start.time)
                .setEndDate(end.time)
                .build()
            val kpg = KeyPairGenerator.getInstance("RSA", ANDROID_KEYSTORE)
            kpg.initialize(spec)
            kpg.generateKeyPair()
        }

        val entry = ks.getEntry(RSA_KEY_ALIAS, null) as KeyStore.PrivateKeyEntry
        val store = ctx.getSharedPreferences(KEYSTORE_PREFS, Context.MODE_PRIVATE)
        val wrapped = store.getString(KEY_WRAPPED_AES, null)
        if (!wrapped.isNullOrEmpty()) {
            val rsaDecrypt = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            rsaDecrypt.init(Cipher.DECRYPT_MODE, entry.privateKey)
            val rawKey = rsaDecrypt.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
            return SecretKeySpec(rawKey, "AES")
        }

        val rawKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val rsaEncrypt = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        rsaEncrypt.init(Cipher.ENCRYPT_MODE, entry.certificate.publicKey)
        val encryptedKey = Base64.encodeToString(rsaEncrypt.doFinal(rawKey), Base64.NO_WRAP)
        store.edit().putString(KEY_WRAPPED_AES, encryptedKey).apply()
        return SecretKeySpec(rawKey, "AES")
    }
}
