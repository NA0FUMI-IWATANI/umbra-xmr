package app.umbra.xmr.real

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cofre local + criptografia de backup.
 *
 * - Segredos no aparelho (frase, senha da carteira) são cifrados com uma
 *   chave AES-256-GCM gerada e guardada no Android Keystore (nunca sai do
 *   hardware quando há TEE/StrongBox). O arquivo cifrado fica no
 *   armazenamento privado do app.
 * - Backup para o Google Drive é cifrado NO APARELHO com a senha do cofre
 *   do usuário: PBKDF2-HMAC-SHA512 (600 mil iterações, sal aleatório de
 *   16 bytes) + AES-256-GCM (AEAD). O Google só recebe bytes cifrados.
 *   Formato do arquivo: "UMBRA1" | sal(16) | iv(12) | ciphertext+tag.
 */
object Vault {
    private const val KEY_ALIAS = "umbra_vault_key"
    private const val PREFS = "umbra_vault"
    private const val BACKUP_MAGIC = "UMBRA1"
    private const val PBKDF2_ITERATIONS = 600_000

    private fun keystoreKey(): javax.crypto.SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun putSecret(ctx: Context, name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val ct = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val blob = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(ct, Base64.NO_WRAP)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(name, blob).apply()
    }

    fun getSecret(ctx: Context, name: String): String? {
        val blob = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(name, null)
            ?: return null
        val (ivB64, ctB64) = blob.split(":", limit = 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, keystoreKey(),
            GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
        )
        return String(cipher.doFinal(Base64.decode(ctB64, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    fun removeSecret(ctx: Context, name: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(name).apply()
    }

    // ---------- PIN do app (hash com sal, nunca o PIN puro) ----------

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt, 120_000)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("pin_hash", Base64.encodeToString(salt + hash, Base64.NO_WRAP))
            .apply()
    }

    fun hasPin(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("pin_hash")

    fun checkPin(ctx: Context, pin: String): Boolean {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("pin_hash", null) ?: return false
        val bytes = Base64.decode(raw, Base64.NO_WRAP)
        val salt = bytes.copyOfRange(0, 16)
        val expected = bytes.copyOfRange(16, bytes.size)
        val actual = pbkdf2(pin, salt, 120_000)
        return constantTimeEquals(expected, actual)
    }

    fun clearPin(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("pin_hash").apply()
    }

    // ---------- Backup criptografado (Google Drive) ----------

    fun encryptBackup(plaintext: String, vaultPassword: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = SecretKeySpec(pbkdf2(vaultPassword, salt, PBKDF2_ITERATIONS), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return BACKUP_MAGIC.toByteArray(Charsets.US_ASCII) + salt + iv + ct
    }

    /** Lança exceção se a senha estiver errada ou o arquivo for inválido. */
    fun decryptBackup(data: ByteArray, vaultPassword: String): String {
        require(data.size > 6 + 16 + 12 + 16) { "Arquivo de backup inválido" }
        require(String(data.copyOfRange(0, 6), Charsets.US_ASCII) == BACKUP_MAGIC) {
            "Arquivo de backup inválido"
        }
        val salt = data.copyOfRange(6, 22)
        val iv = data.copyOfRange(22, 34)
        val ct = data.copyOfRange(34, data.size)
        val key = SecretKeySpec(pbkdf2(vaultPassword, salt, PBKDF2_ITERATIONS), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512").generateSecret(spec).encoded
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }
}
