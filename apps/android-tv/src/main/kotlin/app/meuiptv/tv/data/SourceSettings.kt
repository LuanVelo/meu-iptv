package app.meuiptv.tv.data

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.meuiptv.core.source.SourceConfig
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fonte configurada, salva só no aparelho.
 * Links e logins levam usuário e senha: vão criptografados com uma chave do Android Keystore
 * (a chave nunca sai do aparelho; um backup das preferências não serve em outro lugar).
 */
class SourceSettings(private val prefs: SharedPreferences) {

    fun load(): SourceConfig? = runCatching {
        when (prefs.getString(KEY_TYPE, TYPE_M3U)) {
            TYPE_XTREAM -> {
                val server = prefs.getString(KEY_XT_SERVER, null) ?: return null
                SourceConfig.Xtream(server, Crypto.decrypt(prefs.getString(KEY_XT_USER, null) ?: return null),
                    Crypto.decrypt(prefs.getString(KEY_XT_PASS, null) ?: return null),
                    prefs.getString(KEY_XT_M3U, null)?.let(Crypto::decrypt))
            }
            else -> {
                val url = prefs.getString(KEY_M3U_ENC, null)?.let(Crypto::decrypt)
                    ?: prefs.getString(KEY_M3U, null) // versões antigas guardavam em texto
                    ?: return null
                if (url.isBlank()) return null
                val epg = prefs.getString(KEY_EPG, null).orEmpty().split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }
                SourceConfig.M3u(url, epg)
            }
        }
    }.getOrNull() // chave perdida (app reinstalado de outro jeito): pede a fonte de novo

    fun save(config: SourceConfig) {
        val e = prefs.edit().clear()
        when (config) {
            is SourceConfig.M3u -> e.putString(KEY_TYPE, TYPE_M3U)
                .putString(KEY_M3U_ENC, Crypto.encrypt(config.url.trim()))
                .putString(KEY_EPG, config.epgUrls.joinToString("\n"))
            is SourceConfig.Xtream -> e.putString(KEY_TYPE, TYPE_XTREAM)
                .putString(KEY_XT_SERVER, config.server.trim())
                .putString(KEY_XT_USER, Crypto.encrypt(config.user.trim()))
                .putString(KEY_XT_PASS, Crypto.encrypt(config.pass))
                .apply { config.m3uLink?.let { putString(KEY_XT_M3U, Crypto.encrypt(it)) } }
        }
        e.apply()
    }

    private companion object {
        const val KEY_TYPE = "source_type"
        const val TYPE_M3U = "m3u"
        const val TYPE_XTREAM = "xtream"
        const val KEY_M3U = "source_m3u_url"
        const val KEY_M3U_ENC = "source_m3u_url_enc"
        const val KEY_EPG = "source_m3u_epg"
        const val KEY_XT_SERVER = "source_xt_server"
        const val KEY_XT_USER = "source_xt_user"
        const val KEY_XT_PASS = "source_xt_pass"
        const val KEY_XT_M3U = "source_xt_m3u_enc"
    }
}

/** AES-GCM com chave no Android Keystore (API 23+). Saída: base64(iv | texto cifrado). */
private object Crypto {
    private const val ALIAS = "meuiptv-source"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    fun decrypt(enc: String): String {
        val all = Base64.decode(enc, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12)) }
        return String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    }
}
