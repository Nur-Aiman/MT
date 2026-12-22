package com.murajaah.sabaqwidget

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.UUID

object Settings {
    private const val ALIAS = "sabaq_widget_token"
    const val ENDPOINT = "https://murajaah-tracker-api.onrender.com/murajaah/sabaqtracker/widget"
    const val TRACKER = "https://murajaah-tracker.onrender.com/#/surahList?sabaq=1"
    fun prefs(c: Context) = c.getSharedPreferences("sabaq_widget", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    @Synchronized fun save(c: Context, token: String) {
        require(Regex("[a-fA-F0-9]{64}").matches(token))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(prefs(c).edit().putString("token", encrypted).putString("generation", UUID.randomUUID().toString())
            .remove("payload").remove("updated").remove("error").commit())
    }
    @Synchronized fun view(c: Context): Map<String, Any?> {
        val p = prefs(c)
        return mapOf("payload" to p.getString("payload", null), "updated" to p.getLong("updated", 0L), "error" to p.getString("error", null), "configured" to p.contains("token"))
    }
    @Synchronized fun clear(c: Context) {
        check(prefs(c).edit().clear().commit())
    }
    @Synchronized fun credentials(c: Context): Pair<String,String>? {
        val p = prefs(c)
        val encoded = p.getString("token", null) ?: return null
        val generation = p.getString("generation", null) ?: return null
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0,12)))
        }
        return generation to String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }
    @Synchronized fun result(c: Context, generation: String, payload: String?, error: String?) {
        val p = prefs(c)
        if (p.getString("generation", null) != generation) return
        val edit = p.edit().putString("error", error)
        if (payload != null) edit.putString("payload", payload).putLong("updated", System.currentTimeMillis())
        edit.apply()
    }
}
