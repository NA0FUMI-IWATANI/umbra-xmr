package app.umbra.xmr.real

import android.net.Uri
import java.security.SecureRandom

/**
 * Cobrança por aproximação Umbra.
 *
 * Formato (URI, também gravável em tag NDEF):
 *   umbra://pay?addr=<endereço Monero>&amount=<XMR decimal>&label=<texto>&nonce=<hex>
 *
 * - addr: endereço de recebimento (subendereço novo por cobrança quando possível)
 * - amount: valor em XMR (opcional na tag de receber; quem paga digita)
 * - nonce: código único anti-repetição da cobrança
 *
 * A cobrança NÃO autoriza gasto: quem paga sempre vê valor/endereço na tela
 * e confirma com PIN/biometria antes de assinar e enviar.
 */
data class NfcCharge(
    val address: String,
    val amountXmr: String?,
    val label: String?,
    val nonce: String
) {
    fun toUri(): String {
        val b = Uri.Builder().scheme("umbra").authority("pay")
            .appendQueryParameter("addr", address)
            .appendQueryParameter("nonce", nonce)
        if (!amountXmr.isNullOrBlank()) b.appendQueryParameter("amount", amountXmr)
        if (!label.isNullOrBlank()) b.appendQueryParameter("label", label)
        return b.build().toString()
    }

    companion object {
        fun newNonce(): String {
            val bytes = ByteArray(8).also { SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun parse(uriString: String): NfcCharge? {
            return try {
                val uri = Uri.parse(uriString.trim())
                if (uri.scheme != "umbra" || uri.host != "pay") return null
                val addr = uri.getQueryParameter("addr")?.takeIf { it.isNotBlank() } ?: return null
                NfcCharge(
                    address = addr,
                    amountXmr = uri.getQueryParameter("amount"),
                    label = uri.getQueryParameter("label"),
                    nonce = uri.getQueryParameter("nonce") ?: ""
                )
            } catch (e: Exception) {
                null
            }
        }

        /** Endereço Monero cru ou URI monero: também são aceitos ao ler tag/QR. */
        fun parseAny(text: String): NfcCharge? {
            val t = text.trim()
            parse(t)?.let { return it }
            if (t.startsWith("monero:")) {
                val rest = t.removePrefix("monero:")
                val addr = rest.substringBefore("?")
                val amount = Uri.parse(t).getQueryParameter("tx_amount")
                if (addr.isNotBlank()) return NfcCharge(addr, amount, null, "")
            }
            // Endereço Monero: base58, 95 (padrão/sub) ou 106 (integrado) caracteres
            if ((t.length == 95 || t.length == 106) && t.all { it.isLetterOrDigit() }) {
                return NfcCharge(t, null, null, "")
            }
            return null
        }
    }
}

/** AID proprietário do HCE Umbra: F0 + "UMBRAXMR". */
object UmbraAid {
    val BYTES: ByteArray = byteArrayOf(
        0xF0.toByte(), 0x55, 0x4D, 0x42, 0x52, 0x41, 0x58, 0x4D, 0x52
    )

    fun selectApdu(): ByteArray =
        byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, BYTES.size.toByte()) + BYTES + byteArrayOf(0x00)

    /** Comando proprietário: ler a cobrança atual (resposta em blocos de até 240 bytes). */
    fun getChargeApdu(offset: Int): ByteArray =
        byteArrayOf(0x80.toByte(), 0x10, (offset shr 8).toByte(), offset.toByte(), 0x00)
}
