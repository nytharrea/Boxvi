package app.boxvi.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Vault(ctx: Context) : uniffi.boxvi.SecureStorage {
    private val prefs = ctx.getSharedPreferences("privateKeys", Context.MODE_PRIVATE)
    private val alias = "Boxvi.account.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    override fun saved() = runCatching{prefs.contains("account")}.getOrDefault(false)
    override fun load(slot:String):String? = runCatching{read(slot)}.getOrNull()
    override fun store(slot:String,value:String) = runCatching{save(slot,value)}.isSuccess
    override fun erase() = runCatching{clear()}.isSuccess
    private fun clear() {
        val removed = prefs.edit().clear().commit()
        store().deleteEntry(alias)
        check(removed)
    }
    private fun key(): SecretKey {
        (store().getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        }.generateKey()
    }
    private fun save(id:String, value:String) {
        if(value.isBlank()) { check(prefs.edit().remove(id).commit()); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        cipher.updateAAD(id.toByteArray())
        val data = value.toByteArray()
        try {
            val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(data), Base64.NO_WRAP)
            check(prefs.edit().putString(id,encoded).commit())
        } finally { data.fill(0) }
    }
    private fun read(id:String):String {
        val raw = Base64.decode(prefs.getString(id,null) ?: return "", Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,raw,0,12))
        cipher.updateAAD(id.toByteArray())
        val bytes = cipher.doFinal(raw,12,raw.size-12)
        return try { bytes.decodeToString() } finally { bytes.fill(0) }
    }
}
