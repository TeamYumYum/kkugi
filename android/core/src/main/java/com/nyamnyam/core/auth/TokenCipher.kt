package com.nyamnyam.core.auth

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.security.KeyStore
import java.util.Base64

/** 토큰 문자열을 저장용 문자열로 암호화한다. 복호화하지 못하면 예외를 던진다. 디스크와 Keystore를 쓰므로 메인 스레드에서 부르지 않는다. */
interface TokenCipher {
    fun encrypt(plain: String): String

    fun decrypt(cipherText: String): String

    /** 키를 버리고 다음 호출 때 새로 만든다. 저장된 암호문은 더 이상 풀 수 없으므로 함께 지운다 */
    fun reset()
}

/**
 * Tink AEAD(AES256-GCM). Tink 키셋은 앱 전용 SharedPreferences에 두고, Keystore를 쓸 수 있는 기기에서는 그 키셋을 Android Keystore의
 * 마스터 키로 감싼다. Keystore를 쓸 수 없는 기기에서는 Tink가 키셋을 감싸지 않고 둔다. 키셋 파일은 백업·기기 이전에서 뺀다(app의 data_extraction_rules).
 *
 * Keystore 마스터 키가 사라지면(기기 잠금 방식 변경, Keystore 초기화) 저장된 키셋을 열 수 없다. Tink는 그 키셋을 지우지 않으므로,
 * 키셋을 여는 데 실패하면 키셋과 마스터 키를 지우고 새로 만든다. 이전 토큰은 버려지고 회원은 다시 로그인한다(플랜 5-1).
 */
class TinkTokenCipher(
    private val context: Context,
) : TokenCipher {
    @Volatile
    private var aead: Aead? = null

    override fun encrypt(plain: String): String = Base64.getEncoder().encodeToString(aead().encrypt(plain.toByteArray(), ASSOCIATED_DATA))

    override fun decrypt(cipherText: String): String = String(aead().decrypt(Base64.getDecoder().decode(cipherText), ASSOCIATED_DATA))

    @Synchronized
    override fun reset() {
        aead = null
        deleteKeys()
    }

    @Synchronized
    private fun aead(): Aead =
        aead ?: try {
            build()
        } catch (e: Exception) {
            // 열 수 없는 키셋을 남겨 두면 이후 모든 저장이 실패한다. 지우고 한 번만 다시 만든다
            deleteKeys()
            build()
        }.also { aead = it }

    private fun build(): Aead {
        AeadConfig.register()
        return AndroidKeysetManager
            .Builder()
            .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    private fun deleteKeys() {
        context.deleteSharedPreferences(KEYSET_PREFS)
        runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(MASTER_KEY_ALIAS)
        }
    }

    companion object {
        const val KEYSET_PREFS = "kkugi_auth_keyset"
        private const val KEYSET_NAME = "kkugi_auth_keyset"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "kkugi_auth_master_key"
        private const val MASTER_KEY_URI = "android-keystore://$MASTER_KEY_ALIAS"

        /** 다른 용도의 암호문을 토큰으로 착각하지 않게 붙이는 연관 데이터 */
        private val ASSOCIATED_DATA = "kkugi-auth-token".toByteArray()
    }
}
