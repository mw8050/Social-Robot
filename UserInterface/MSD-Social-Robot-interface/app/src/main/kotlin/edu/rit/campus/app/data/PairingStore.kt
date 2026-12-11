package edu.rit.campus.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Pairing credentials are encrypted with an app-specific, non-exportable Android Keystore key. */
class PairingStore(context:Context) {
    private val prefs=context.getSharedPreferences("robot-pairing",Context.MODE_PRIVATE)
    private val alias="rit-campus-pairing-v1"
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias,null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    @Synchronized fun load():RobotPairing? {
        val stored=prefs.getString("encrypted",null) ?: return null
        require(stored.length<=65_536)
        val bytes=Base64.decode(stored,Base64.NO_WRAP)
        require(bytes.size>12)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
        cipher.updateAAD(alias.toByteArray())
        return offlineJson.decodeFromString<RobotPairing>(cipher.doFinal(bytes.copyOfRange(12,bytes.size)).toString(Charsets.UTF_8)).also(::validatePairing)
    }
    @Synchronized fun save(pairing:RobotPairing) {
        validatePairing(pairing)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key());cipher.updateAAD(alias.toByteArray())
        require(cipher.iv.size==12)
        val bytes=cipher.iv+cipher.doFinal(offlineJson.encodeToString(pairing).toByteArray())
        check(prefs.edit().putString("encrypted",Base64.encodeToString(bytes,Base64.NO_WRAP)).commit()) { "Connection could not be saved" }
    }
    @Synchronized fun clear() { check(prefs.edit().clear().commit()) }
}
