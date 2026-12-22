package app.umbra.xmr.real

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import im.molly.monero.sdk.Ledger
import im.molly.monero.sdk.Mainnet
import im.molly.monero.sdk.MoneroAmount
import im.molly.monero.sdk.MoneroCurrency
import im.molly.monero.sdk.MoneroNetwork
import im.molly.monero.sdk.MoneroNodeClient
import im.molly.monero.sdk.MoneroWallet
import im.molly.monero.sdk.PaymentDetail
import im.molly.monero.sdk.PaymentRequest
import im.molly.monero.sdk.PublicAddress
import im.molly.monero.sdk.RemoteNode
import im.molly.monero.sdk.RestorePoint
import im.molly.monero.sdk.Stagenet
import im.molly.monero.sdk.Testnet
import im.molly.monero.sdk.WalletDataStore
import im.molly.monero.sdk.WalletProvider
import im.molly.monero.sdk.loadbalancer.FirstRule
import im.molly.monero.sdk.mnemonics.MoneroMnemonic
import im.molly.monero.sdk.mnemonics.toSecretKey
import im.molly.monero.sdk.service.SandboxedWalletService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.time.Instant
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Carteira Monero REAL sobre o Monero Wallet SDK (equipe Molly), que embute
 * o wallet2 oficial em processo sandbox isolado.
 *
 * - Seed/chaves nunca saem do aparelho; o arquivo da carteira é cifrado com
 *   AES-256-GCM cuja chave vive no Android Keystore.
 * - Nó remoto é só fonte de blocos: não vê chave/saldo/histórico e não pode
 *   gastar nem congelar nada. Padrão: nós públicos conhecidos (com sonda de
 *   disponibilidade na abertura); configurável para servidor próprio/local.
 */
class WalletManager(private val ctx: Context) {

    enum class Net(val sdk: MoneroNetwork, val label: String) {
        MAINNET(Mainnet, "Mainnet (dinheiro real)"),
        TESTNET(Testnet, "Testnet (teste)"),
        STAGENET(Stagenet, "Stagenet (teste)")
    }

    private val prefs = ctx.getSharedPreferences("umbra_wallet", Context.MODE_PRIVATE)

    var provider: WalletProvider? = null
        private set
    var wallet: MoneroWallet? = null
        private set
    private var nodeClient: MoneroNodeClient? = null

    val ledgerFlow = MutableStateFlow<Ledger?>(null)
    val syncState = MutableStateFlow("Carteira fechada")
    val nodeInUse = MutableStateFlow("")

    var network: Net
        get() = Net.valueOf(prefs.getString("network", Net.MAINNET.name)!!)
        set(v) = prefs.edit().putString("network", v.name).apply()

    /** "official" | "custom" (servidor local/próprio) */
    var nodeMode: String
        get() = prefs.getString("node_mode", "official")!!
        set(v) = prefs.edit().putString("node_mode", v).apply()

    var customNodeUrl: String
        get() = prefs.getString("custom_node", "")!!
        set(v) = prefs.edit().putString("custom_node", v.trim()).apply()

    fun hasWallet(): Boolean = walletFile().exists() && prefs.contains("address")

    fun savedAddress(): String? = prefs.getString("address", null)

    private fun walletFile(): File = File(ctx.filesDir, "wallet-${network.name.lowercase()}.enc")

    // ---------- armazenamento cifrado da carteira ----------

    private inner class EncryptedFileStore(private val file: File) : WalletDataStore {
        override suspend fun load(): InputStream {
            if (!file.exists()) throw IOException("Arquivo da carteira não existe")
            val raw = file.readBytes()
            val iv = raw.copyOfRange(0, 12)
            val ct = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, fileKey(), GCMParameterSpec(128, iv))
            return ByteArrayInputStream(cipher.doFinal(ct))
        }

        override suspend fun save(writer: (OutputStream) -> Unit, overwrite: Boolean) {
            if (file.exists() && !overwrite) throw IOException("Carteira já existe")
            val buffer = ByteArrayOutputStream()
            writer(buffer)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, fileKey())
            val ct = cipher.doFinal(buffer.toByteArray())
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeBytes(cipher.iv + ct)
            if (!tmp.renameTo(file)) {
                file.writeBytes(cipher.iv + ct)
                tmp.delete()
            }
        }
    }

    private fun fileKey(): javax.crypto.SecretKey {
        val alias = "umbra_wallet_file_key"
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    // ---------- nós ----------

    private fun defaultNodes(net: Net): List<String> = when (net) {
        Net.MAINNET -> listOf(
            "http://xmr-node.cakewallet.com:18081",
            "http://node.sethforprivacy.com:18089",
            "http://node.monerodevs.org:18089"
        )
        Net.TESTNET -> listOf("http://node2.monerodevs.org:28089")
        Net.STAGENET -> listOf("http://stagenet.community.rino.io:38081")
    }

    /** Sonda os nós e devolve a lista começando pelo primeiro que responder. */
    private suspend fun probeNodes(urls: List<String>): List<String> =
        withContext(Dispatchers.IO) {
            val client = OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
            val alive = mutableListOf<String>()
            val dead = mutableListOf<String>()
            for (url in urls) {
                try {
                    val req = Request.Builder().url("$url/get_height").build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) alive.add(url) else dead.add(url)
                    }
                } catch (e: Exception) {
                    dead.add(url)
                }
            }
            alive + dead
        }

    private suspend fun buildNodeClient(): MoneroNodeClient {
        val urls = if (nodeMode == "custom" && customNodeUrl.isNotBlank()) {
            listOf(customNodeUrl)
        } else {
            probeNodes(defaultNodes(network))
        }
        nodeInUse.value = urls.firstOrNull() ?: ""
        val nodes = urls.map { RemoteNode(it, network.sdk) }
        return MoneroNodeClient.create(
            network = network.sdk,
            remoteNodes = kotlinx.coroutines.flow.flowOf(nodes),
            loadBalancerRule = FirstRule,
            httpClient = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        )
    }

    private suspend fun ensureProvider(): WalletProvider {
        provider?.let { return it }
        val p = SandboxedWalletService.connect(ctx)
        provider = p
        return p
    }

    // ---------- ciclo de vida ----------

    /**
     * Cria carteira nova. Retorna a frase de 25 palavras (mostrar 1x, anotar em papel).
     * A chave de gasto é gerada neste aparelho (SecureRandom, reduzida mod l —
     * o mesmo sc_reduce32 do Monero), a frase é derivada dela e a carteira é
     * criada a partir dela: frase e carteira sempre conferem.
     */
    suspend fun createWallet(): String = withContext(Dispatchers.IO) {
        closeWallet()
        val file = walletFile()
        if (file.exists()) file.delete()
        nodeClient = buildNodeClient()
        val entropy = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val spendKeyBytes = reduceScalar(entropy)
        val phrase = MoneroMnemonic.generateMnemonic(spendKeyBytes, Locale.US).use { code ->
            String(code.words)
        }
        val spendKey = im.molly.monero.sdk.SecretKey(spendKeyBytes)
        try {
            val w = ensureProvider().restoreWallet(
                network = network.sdk,
                dataStore = EncryptedFileStore(file),
                client = nodeClient,
                secretSpendKey = spendKey,
                restorePoint = RestorePoint.creationTime(Instant.now())
            )
            w.save()
            wallet = w
            prefs.edit().putString("address", w.publicAddress.address).apply()
            // Frase guardada cifrada (Keystore) só para backup/exportação pelo dono.
            Vault.putSecret(ctx, "seed_phrase", phrase)
            phrase
        } finally {
            spendKey.destroy()
            entropy.fill(0)
            spendKeyBytes.fill(0)
        }
    }

    /** sc_reduce32: reduz um escalar de 32 bytes (little-endian) módulo l (ordem do grupo). */
    private fun reduceScalar(bytes: ByteArray): ByteArray {
        val l = java.math.BigInteger(
            "1000000000000000000000000000000014def9dea2f79cd65812631a5cf5d3ed", 16
        )
        val value = java.math.BigInteger(1, bytes.reversedArray())
        val reduced = value.mod(l)
        val out = ByteArray(32)
        val raw = reduced.toByteArray() // big-endian, pode ter byte de sinal
        val src = if (raw.size > 32) raw.copyOfRange(raw.size - 32, raw.size) else raw
        for (i in src.indices) out[i] = src[src.size - 1 - i]
        return out
    }

    /** Restaura a partir da frase de 25 palavras. restoreHeight 0 = desde o início. */
    suspend fun restoreWallet(phrase: String, restoreHeight: Long = 0): Unit =
        withContext(Dispatchers.IO) {
            val clean = phrase.trim().lowercase().replace(Regex("\\s+"), " ")
            val spendKey = MoneroMnemonic.recoverEntropy(clean)?.use { it.toSecretKey() }
                ?: throw IllegalArgumentException(
                    "Frase inválida: confira as 25 palavras e a ordem."
                )
            try {
                closeWallet()
                val file = walletFile()
                if (file.exists()) file.delete()
                nodeClient = buildNodeClient()
                val restorePoint = if (restoreHeight > 0) {
                    RestorePoint.blockHeight(restoreHeight.toInt())
                } else {
                    RestorePoint.Genesis
                }
                val w = ensureProvider().restoreWallet(
                    network = network.sdk,
                    dataStore = EncryptedFileStore(file),
                    client = nodeClient,
                    secretSpendKey = spendKey,
                    restorePoint = restorePoint
                )
                w.save()
                wallet = w
                prefs.edit().putString("address", w.publicAddress.address).apply()
                Vault.putSecret(ctx, "seed_phrase", clean)
            } finally {
                spendKey.destroy()
            }
        }

    suspend fun openWallet(): Unit = withContext(Dispatchers.IO) {
        if (wallet != null) return@withContext
        nodeClient = buildNodeClient()
        val w = ensureProvider().openWallet(
            network = network.sdk,
            dataStore = EncryptedFileStore(walletFile()),
            client = nodeClient
        )
        wallet = w
        prefs.edit().putString("address", w.publicAddress.address).apply()
    }

    fun closeWallet() {
        try { wallet?.close() } catch (e: Exception) { }
        wallet = null
        try { nodeClient?.close() } catch (e: Exception) { }
        nodeClient = null
        ledgerFlow.value = null
    }

    fun shutdown() {
        closeWallet()
        try { provider?.disconnect() } catch (e: Exception) { }
        provider = null
    }

    /** Apaga a carteira deste aparelho (a frase continua valendo em outro lugar). */
    fun wipeWallet() {
        closeWallet()
        walletFile().delete()
        prefs.edit().remove("address").apply()
        Vault.removeSecret(ctx, "seed_phrase")
    }

    // ---------- sincronização / saldo / extrato ----------

    /** Loop de sincronização: refresh + salvar, a cada ~15s. Cancelar a coroutine para. */
    suspend fun syncLoop() {
        val w = wallet ?: return
        // Coleta o ledger em paralelo
        kotlinx.coroutines.coroutineScope {
            val collectJob = launch(Dispatchers.IO) {
                w.ledger().collect { ledger -> ledgerFlow.value = ledger }
            }
            try {
                while (true) {
                    try {
                        syncState.value = "Sincronizando com ${nodeInUse.value}…"
                        val result = w.awaitRefresh()
                        w.save()
                        syncState.value = if (result.isError()) {
                            "Erro de sincronização (nó ${nodeInUse.value})"
                        } else {
                            "Sincronizado · bloco ${result.blockchainTime.height}"
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        syncState.value = "Sem conexão com o nó: ${e.message ?: e.javaClass.simpleName}"
                    }
                    delay(15_000)
                }
            } finally {
                collectJob.cancel()
            }
        }
    }

    fun balanceTotal(): MoneroAmount? = ledgerFlow.value?.getBalance()?.totalAmount

    fun balanceUnlocked(): MoneroAmount? {
        val ledger = ledgerFlow.value ?: return null
        return ledger.getBalance().unlockedAmountAt(
            ledger.checkedAt.withTimestamp(Instant.now())
        )
    }

    // ---------- enviar / receber ----------

    data class SendPreview(val fee: MoneroAmount, val total: MoneroAmount, val txCount: Int)

    /**
     * Monta a transação e devolve prévia (taxa/total) SEM enviar.
     * O envio só acontece em confirmSend(), após confirmação do usuário.
     */
    private var pendingTransfer: im.molly.monero.sdk.PendingTransfer? = null

    suspend fun prepareSend(address: String, amountXmr: String): SendPreview =
        withContext(Dispatchers.IO) {
            val w = wallet ?: throw IllegalStateException("Carteira fechada")
            pendingTransfer?.close()
            pendingTransfer = null
            val amount = MoneroCurrency.parse(amountXmr.replace(",", "."))
            require(amount.atomicUnits > 0) { "Valor inválido" }
            val recipient = PublicAddress.parse(address.trim())
            require(recipient.network == network.sdk) {
                "Endereço é de outra rede (${recipient.network}); carteira está em ${network.label}"
            }
            val pending = w.createTransfer(
                PaymentRequest(
                    paymentDetails = listOf(
                        PaymentDetail(amount = amount, recipientAddress = recipient)
                    ),
                    spendingAccountIndex = 0
                )
            )
            pendingTransfer = pending
            SendPreview(pending.fee, pending.amount, pending.txCount)
        }

    /** Assina e transmite a transação preparada. Só chamar após confirmação explícita. */
    suspend fun confirmSend(): Boolean = withContext(Dispatchers.IO) {
        val w = wallet ?: throw IllegalStateException("Carteira fechada")
        val pending = pendingTransfer ?: throw IllegalStateException("Nenhuma transação preparada")
        pendingTransfer = null
        val ok = pending.use { it.commit() }
        if (ok) w.save()
        ok
    }

    fun cancelSend() {
        pendingTransfer?.close()
        pendingTransfer = null
    }

    suspend fun newSubAddress(): String = withContext(Dispatchers.IO) {
        val w = wallet ?: throw IllegalStateException("Carteira fechada")
        val sub = w.createSubAddressForAccount(0)
        w.save()
        sub.address
    }

    fun primaryAddress(): String? = wallet?.publicAddress?.address ?: savedAddress()

    fun seedPhrase(): String? = Vault.getSecret(ctx, "seed_phrase")

    companion object {
        fun formatXmr(amount: MoneroAmount?): String =
            if (amount == null) "—" else MoneroCurrency.format(amount, 6) + " XMR"

        fun base64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}
