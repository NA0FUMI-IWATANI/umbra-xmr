package app.umbra.xmr.real

import android.content.Context
import android.nfc.cardemulation.HostApduService
import android.os.Bundle

/**
 * HCE: quando o usuário está cobrando por aproximação, este serviço entrega
 * a cobrança (URI umbra://pay?...) para o celular de quem paga.
 *
 * Só entrega dados públicos de cobrança (endereço + valor + nonce).
 * Nunca entrega chave, frase ou qualquer segredo, e não autoriza gasto:
 * quem paga confirma no aparelho dele.
 */
class UmbraHceService : HostApduService() {

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        if (commandApdu == null || commandApdu.size < 4) return SW_UNKNOWN
        val ins = commandApdu[1]
        return when (ins) {
            // SELECT AID
            0xA4.toByte() -> {
                val charge = currentCharge(this)
                if (charge.isNullOrBlank()) SW_NOT_FOUND else SW_OK
            }
            // GET CHARGE (proprietário): P1P2 = offset, resposta = bloco + 9000,
            // ou 61xx se ainda houver dados.
            0x10.toByte() -> {
                val charge = currentCharge(this)?.toByteArray(Charsets.UTF_8)
                    ?: return SW_NOT_FOUND
                val offset = ((commandApdu[2].toInt() and 0xFF) shl 8) or
                    (commandApdu[3].toInt() and 0xFF)
                if (offset >= charge.size) return SW_OK
                val end = minOf(offset + 240, charge.size)
                val chunk = charge.copyOfRange(offset, end)
                val remaining = charge.size - end
                if (remaining > 0) {
                    chunk + byteArrayOf(0x61, minOf(remaining, 0xFF).toByte())
                } else {
                    chunk + SW_OK
                }
            }
            else -> SW_UNKNOWN
        }
    }

    override fun onDeactivated(reason: Int) {
        // Cobrança continua válida até o usuário cancelar ou expirar na UI.
    }

    companion object {
        private val SW_OK = byteArrayOf(0x90.toByte(), 0x00)
        private val SW_NOT_FOUND = byteArrayOf(0x6A.toByte(), 0x82.toByte())
        private val SW_UNKNOWN = byteArrayOf(0x6D.toByte(), 0x00)
        private const val PREFS = "umbra_nfc"
        private const val KEY_CHARGE = "current_charge"
        private const val KEY_CHARGE_TS = "current_charge_ts"
        private const val CHARGE_TTL_MS = 5 * 60 * 1000L

        fun setCurrentCharge(ctx: Context, chargeUri: String?) {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (chargeUri == null) {
                prefs.edit().remove(KEY_CHARGE).remove(KEY_CHARGE_TS).apply()
            } else {
                prefs.edit()
                    .putString(KEY_CHARGE, chargeUri)
                    .putLong(KEY_CHARGE_TS, System.currentTimeMillis())
                    .apply()
            }
        }

        fun currentCharge(ctx: Context): String? {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ts = prefs.getLong(KEY_CHARGE_TS, 0L)
            if (System.currentTimeMillis() - ts > CHARGE_TTL_MS) return null
            return prefs.getString(KEY_CHARGE, null)
        }
    }
}
