package app.umbra.xmr.real

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import im.molly.monero.sdk.MoneroAmount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Umbra XMR — versão real.
 * Carteira Monero sem custódia (wallet2 oficial via Molly SDK), NFC
 * celular↔celular, cartão/tag registrada e backup criptografado opcional
 * no Google Drive. Avisos de uso seguro fazem parte do app: sem auditoria,
 * testar com valor pequeno, frase de 25 palavras é o backup principal.
 */
class MainActivity : FragmentActivity() {

    companion object {
        val BG = Color.parseColor("#FBFDFB")
        val INK = Color.parseColor("#0D3B24")
        val GREEN = Color.parseColor("#0B6B3A")
        val GREEN2 = Color.parseColor("#12A058")
        val GREEN_TXT = Color.parseColor("#173D29")
        val MUTED = Color.parseColor("#6D8073")
        val FAINT = Color.parseColor("#8A9A8F")
        val BORDER = Color.parseColor("#E4EFE6")
        val SOFT = Color.parseColor("#F2F8F3")
        val AMBER = Color.parseColor("#B7791F")
        val RED = Color.parseColor("#B3261E")
        const val RC_GOOGLE_SIGN_IN = 7001
        const val RC_GOOGLE_RESTORE = 7002
    }

    private lateinit var wm: WalletManager
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var syncJob: Job? = null
    private var collectJob: Job? = null

    private lateinit var content: FrameLayout
    private lateinit var navBar: LinearLayout
    private var currentTab = "home"
    private var unlocked = false
    // Cotação XMR (CoinGecko) na moeda fiduciária escolhida, com cache.
    private var fiatPrices: Map<String, Double> = emptyMap()
    private var fiatPriceTs: Long = 0L
    private val fiatCurrencies = listOf(
        "BRL" to "R$", "USD" to "US$", "EUR" to "€",
        "GBP" to "£", "ARS" to "AR$", "JPY" to "¥"
    )
    private var fiatCurrency: String
        get() = prefs.getString("fiat_currency", "BRL")!!
        set(v) = prefs.edit().putString("fiat_currency", v).apply()

    private enum class NfcMode { NONE, READ_CHARGE, REGISTER_TAG, CARD_ID }
    private var nfcMode = NfcMode.NONE
    private var nfcAdapter: NfcAdapter? = null

    private val prefs by lazy { getSharedPreferences("umbra_ui", Context.MODE_PRIVATE) }

    // ---------- helpers de UI (mesma identidade verde/branco aprovada) ----------

    fun dp(v: Float) = Math.round(v * resources.displayMetrics.density)

    fun round(fill: Int, stroke: Int, radius: Float): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = dp(radius).toFloat()
        if (stroke != 0) g.setStroke(dp(1f), stroke)
        return g
    }

    fun grad(c1: Int, c2: Int, radius: Float): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2))
        g.cornerRadius = dp(radius).toFloat()
        return g
    }

    fun tv(s: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        t.setLineSpacing(0f, 1.25f)
        return t
    }

    fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun lpM(w: Int, h: Int, l: Int, t: Int, r: Int, b: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h)
        p.setMargins(dp(l.toFloat()), dp(t.toFloat()), dp(r.toFloat()), dp(b.toFloat()))
        return p
    }

    fun pad(v: View, l: Int, t: Int, r: Int, b: Int) =
        v.setPadding(dp(l.toFloat()), dp(t.toFloat()), dp(r.toFloat()), dp(b.toFloat()))

    fun card(): LinearLayout {
        val c = col()
        c.background = round(Color.WHITE, BORDER, 24f)
        pad(c, 22, 22, 22, 22)
        c.elevation = dp(2f).toFloat()
        return c
    }

    fun primaryBtn(s: String, onClick: () -> Unit): TextView {
        val b = tv(s, 16f, Color.WHITE, true)
        b.gravity = Gravity.CENTER
        b.background = grad(GREEN2, GREEN, 18f)
        pad(b, 16, 16, 16, 16)
        b.elevation = dp(3f).toFloat()
        b.setOnClickListener { onClick() }
        return b
    }

    fun ghostBtn(s: String, color: Int = GREEN, onClick: () -> Unit): TextView {
        val b = tv(s, 15f, color, true)
        b.gravity = Gravity.CENTER
        b.background = round(Color.WHITE, Color.parseColor("#D8E8DC"), 18f)
        pad(b, 16, 15, 16, 15)
        b.setOnClickListener { onClick() }
        return b
    }

    fun h2(s: String): TextView {
        val t = tv(s, 18f, INK, true)
        t.layoutParams = lpM(-1, -2, 0, 22, 0, 8)
        return t
    }

    fun input(hint: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText {
        val e = EditText(this)
        e.hint = hint
        e.inputType = type
        e.textSize = 15f
        e.setTextColor(GREEN_TXT)
        e.background = round(Color.WHITE, Color.parseColor("#D8E8DC"), 16f)
        pad(e, 16, 14, 16, 14)
        return e
    }

    fun scrollOf(inner: LinearLayout): ScrollView {
        val s = ScrollView(this)
        s.setBackgroundColor(BG)
        pad(inner, 20, 18, 20, 28)
        s.addView(inner)
        return s
    }

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    fun alert(title: String, msg: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("Entendi", null).show()
    }

    fun confirm(title: String, msg: String, okLabel: String, onOk: () -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton(okLabel) { _, _ -> onOk() }
            .show()
    }

    fun busy(label: String): AlertDialog =
        AlertDialog.Builder(this).setMessage(label).setCancelable(false).show()

    // ---------- ciclo de vida ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wm = WalletManager(this)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        val root = col()
        root.setBackgroundColor(BG)
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        navBar = row()
        navBar.setBackgroundColor(Color.WHITE)
        navBar.elevation = dp(8f).toFloat()
        pad(navBar, 6, 8, 6, 10)
        root.addView(navBar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)

        fetchPrice()
        handleNfcIntent(intent)

        when {
            !wm.hasWallet() -> showWelcome()
            Vault.hasPin(this) && !unlocked -> showLock()
            else -> openAndShowHome()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNfcIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (nfcMode != NfcMode.NONE) enableNfcReader()
    }

    override fun onPause() {
        super.onPause()
        try { nfcAdapter?.disableReaderMode(this) } catch (e: Exception) { }
    }

    override fun onDestroy() {
        super.onDestroy()
        syncJob?.cancel()
        collectJob?.cancel()
        uiScope.cancel()
        wm.shutdown()
    }

    private fun fetchPrice() {
        // Cache primeiro (mostra última cotação mesmo offline).
        val cached = prefs.getString("fiat_prices_cache", null)
        if (cached != null) {
            fiatPrices = cached.split(",").mapNotNull {
                val parts = it.split("=")
                if (parts.size == 2) parts[0] to (parts[1].toDoubleOrNull() ?: return@mapNotNull null)
                else null
            }.toMap()
            fiatPriceTs = prefs.getLong("fiat_prices_ts", 0L)
        }
        uiScope.launch(Dispatchers.IO) {
            try {
                val vs = fiatCurrencies.joinToString(",") { it.first.lowercase() }
                val conn = URL(
                    "https://api.coingecko.com/api/v3/simple/price?ids=monero&vs_currencies=$vs"
                ).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "UmbraXMR/1.0")
                val body = conn.inputStream.bufferedReader().readText()
                val json = org.json.JSONObject(body).getJSONObject("monero")
                val prices = mutableMapOf<String, Double>()
                for ((code, _) in fiatCurrencies) {
                    val v = json.optDouble(code.lowercase(), Double.NaN)
                    if (!v.isNaN() && v > 0) prices[code] = v
                }
                if (prices.isNotEmpty()) {
                    fiatPrices = prices
                    fiatPriceTs = System.currentTimeMillis()
                    prefs.edit()
                        .putString("fiat_prices_cache",
                            prices.entries.joinToString(",") { "${it.key}=${it.value}" })
                        .putLong("fiat_prices_ts", fiatPriceTs)
                        .apply()
                }
                withContext(Dispatchers.Main) {
                    if (currentTab == "home" && wm.wallet != null) showTab("home")
                }
            } catch (e: Exception) {
                // Sem cotação (offline/limite da API): usa cache e avisa na tela.
                withContext(Dispatchers.Main) {
                    if (currentTab == "home" && wm.wallet != null) showTab("home")
                }
            }
        }
    }

    private fun fiatOf(amount: MoneroAmount?): String {
        if (amount == null) return ""
        val code = fiatCurrency
        val price = fiatPrices[code] ?: return "cotação $code indisponível (offline?)"
        val symbol = fiatCurrencies.firstOrNull { it.first == code }?.second ?: code
        val v = amount.xmr.multiply(BigDecimal.valueOf(price))
        val stale = System.currentTimeMillis() - fiatPriceTs > 60 * 60 * 1000L
        val fmt = if (code == "JPY") "%,.0f" else "%,.2f"
        return "≈ $symbol " + String.format(Locale("pt", "BR"), fmt, v) +
            if (stale) " (cotação antiga, sem conexão)" else ""
    }

    private fun fiatSelector(): LinearLayout {
        val wrap = col()
        wrap.addView(tv("Moeda do saldo (estimativa; saldo real é em XMR)", 13f, MUTED, true),
            lpM(-1, -2, 0, 10, 0, 6))
        val r = row()
        for ((code, _) in fiatCurrencies) {
            val sel = fiatCurrency == code
            val b = tv(code, 12.5f, if (sel) Color.WHITE else GREEN, true)
            b.gravity = Gravity.CENTER
            b.background = if (sel) grad(GREEN2, GREEN, 14f)
                else round(Color.WHITE, Color.parseColor("#D8E8DC"), 14f)
            pad(b, 4, 9, 4, 9)
            b.setOnClickListener {
                fiatCurrency = code
                fetchPrice()
                showTab(currentTab)
            }
            r.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(3f), 0, dp(3f), 0)
            })
        }
        wrap.addView(r)
        val price = fiatPrices[fiatCurrency]
        wrap.addView(tv(
            if (price != null) {
                val whenStr = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR"))
                    .format(Date(fiatPriceTs))
                "1 XMR ≈ ${fiatCurrencies.first { it.first == fiatCurrency }.second} " +
                    String.format(Locale("pt", "BR"), "%,.2f", price) +
                    " · CoinGecko · $whenStr"
            } else "Sem cotação no momento (offline ou limite da API). O saldo em XMR continua exato.",
            12f, if (price != null) MUTED else AMBER
        ), lpM(-1, -2, 0, 6, 0, 0))
        return wrap
    }

    // ---------- trava PIN / biometria ----------

    private fun biometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS

    /** Confirmação forte para ações sensíveis: biometria/credencial do aparelho, ou PIN do app. */
    private fun authenticate(title: String, subtitle: String, onOk: () -> Unit) {
        if (biometricAvailable()) {
            val prompt = BiometricPrompt(
                this, ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        result: BiometricPrompt.AuthenticationResult
                    ) { onOk() }

                    override fun onAuthenticationError(code: Int, msg: CharSequence) {
                        if (code != BiometricPrompt.ERROR_USER_CANCELED &&
                            code != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                        ) toast("Autenticação cancelada: $msg")
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
            prompt.authenticate(info)
        } else if (Vault.hasPin(this)) {
            pinDialog(title, onOk)
        } else {
            confirm(title, "$subtitle\n\nNenhum PIN/biometria configurado. Configure um PIN na aba Nó para proteger envios.", "Continuar mesmo assim") { onOk() }
        }
    }

    private fun pinDialog(title: String, onOk: () -> Unit) {
        val pin = input("PIN do app", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        AlertDialog.Builder(this).setTitle(title).setView(pin)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Confirmar") { _, _ ->
                if (Vault.checkPin(this, pin.text.toString())) onOk()
                else toast("PIN incorreto")
            }.show()
    }

    private fun showLock() {
        navBar.visibility = View.GONE
        val inner = col()
        inner.gravity = Gravity.CENTER_HORIZONTAL
        inner.addView(tv("Umbra XMR", 30f, INK, true).apply { gravity = Gravity.CENTER },
            lpM(-1, -2, 0, 60, 0, 6))
        inner.addView(tv("Carteira bloqueada", 15f, MUTED).apply { gravity = Gravity.CENTER },
            lpM(-1, -2, 0, 0, 0, 28))
        val pin = input("PIN", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        pin.gravity = Gravity.CENTER
        inner.addView(pin, lpM(-1, -2, 0, 0, 0, 14))
        inner.addView(primaryBtn("Desbloquear") {
            if (Vault.checkPin(this, pin.text.toString())) {
                unlocked = true
                openAndShowHome()
            } else toast("PIN incorreto")
        }, lpM(-1, -2, 0, 0, 0, 12))
        if (biometricAvailable()) {
            inner.addView(ghostBtn("Usar biometria / bloqueio do aparelho") {
                authenticate("Desbloquear Umbra XMR", "Confirme para abrir sua carteira") {
                    unlocked = true
                    openAndShowHome()
                }
            }, lpM(-1, -2, 0, 0, 0, 12))
        }
        content.removeAllViews()
        content.addView(scrollOf(inner))
    }

    // ---------- abertura / sincronização ----------

    private fun openAndShowHome() {
        navBar.visibility = View.VISIBLE
        buildNav()
        showTab("home")
        if (wm.wallet == null) {
            uiScope.launch {
                try {
                    wm.openWallet()
                    startSync()
                    showTab(currentTab)
                } catch (e: Exception) {
                    alert("Erro ao abrir carteira", e.message ?: e.toString())
                }
            }
        } else {
            startSync()
        }
    }

    private fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = uiScope.launch { wm.syncLoop() }
        collectJob?.cancel()
        collectJob = uiScope.launch {
            var lastHeight = -1
            wm.ledgerFlow.collect { ledger ->
                val h = ledger?.checkedAt?.height ?: -1
                if (h != lastHeight && (currentTab == "home" || currentTab == "stmt")) {
                    lastHeight = h
                    showTab(currentTab)
                }
            }
        }
        uiScope.launch {
            wm.syncState.collect {
                if (currentTab == "home" || currentTab == "node") {
                    // Atualização leve: só redesenha a aba Nó; na Home o ledger já redesenha.
                    if (currentTab == "node") showTab("node")
                }
            }
        }
    }

    private fun buildNav() {
        navBar.removeAllViews()
        val items = listOf(
            "home" to "⌂\nInício", "stmt" to "☰\nExtrato", "pay" to "))) \nPagar",
            "card" to "▭\nCartão", "node" to "◉\nNó"
        )
        for ((id, label) in items) {
            val b = tv(label, 12f, if (id == currentTab) GREEN else FAINT, id == currentTab)
            b.gravity = Gravity.CENTER
            pad(b, 4, 6, 4, 6)
            b.setOnClickListener { showTab(id) }
            navBar.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun showTab(tab: String) {
        currentTab = tab
        if (tab != "pay" && tab != "card") nfcMode = NfcMode.NONE
        buildNav()
        val view = when (tab) {
            "home" -> homeScreen()
            "stmt" -> stmtScreen()
            "pay" -> payScreen()
            "card" -> cardScreen()
            else -> nodeScreen()
        }
        content.removeAllViews()
        content.addView(view)
    }

    private fun riskBanner(): LinearLayout {
        val c = col()
        c.background = round(Color.parseColor("#FFF8E6"), Color.parseColor("#F0DFA8"), 18f)
        pad(c, 16, 12, 16, 12)
        c.addView(tv(
            "⚠ Versão real, sem auditoria de segurança. Teste com valor pequeno, " +
                "não guarde todo o seu saldo aqui e anote a frase de 25 palavras em papel.",
            12.5f, Color.parseColor("#7A5A12"), true
        ))
        return c
    }

    // ---------- boas-vindas / criação / restauração ----------

    private fun networkSelector(onChange: () -> Unit): LinearLayout {
        val wrap = col()
        wrap.addView(tv("Rede", 13f, MUTED, true), lpM(-1, -2, 0, 10, 0, 6))
        val r = row()
        for (net in WalletManager.Net.values()) {
            val sel = wm.network == net
            val b = tv(net.label.substringBefore(" ("), 13f, if (sel) Color.WHITE else GREEN, true)
            b.gravity = Gravity.CENTER
            b.background = if (sel) grad(GREEN2, GREEN, 14f)
                else round(Color.WHITE, Color.parseColor("#D8E8DC"), 14f)
            pad(b, 8, 10, 8, 10)
            b.setOnClickListener {
                if (wm.hasWallet() && wm.network != net) {
                    toast("Já existe carteira em ${wm.network.label}. Apague-a na aba Nó para trocar de rede.")
                } else {
                    wm.network = net
                    onChange()
                }
            }
            r.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(3f), 0, dp(3f), 0)
            })
        }
        wrap.addView(r)
        wrap.addView(tv(
            when (wm.network) {
                WalletManager.Net.MAINNET -> "Mainnet usa dinheiro de verdade. Comece com valor pequeno."
                else -> "Rede de teste: moedas sem valor, ideal para aprender o fluxo."
            }, 12f, if (wm.network == WalletManager.Net.MAINNET) AMBER else MUTED
        ), lpM(-1, -2, 0, 6, 0, 0))
        return wrap
    }

    private fun showWelcome() {
        navBar.visibility = View.GONE
        val inner = col()
        inner.addView(tv("Umbra XMR", 32f, INK, true).apply { gravity = Gravity.CENTER },
            lpM(-1, -2, 0, 44, 0, 6))
        inner.addView(tv("Banco Monero sem custódia\nSua chave, seu dinheiro.", 15f, MUTED)
            .apply { gravity = Gravity.CENTER }, lpM(-1, -2, 0, 0, 0, 20))
        inner.addView(riskBanner(), lpM(-1, -2, 0, 0, 0, 18))
        inner.addView(primaryBtn("Criar carteira nova") { createFlow() }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Restaurar com frase de 25 palavras") { restoreFlow() },
            lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Restaurar com conta Google") { googleRestoreFlow() },
            lpM(-1, -2, 0, 0, 0, 8))
        inner.addView(networkSelector { showWelcome() })
        inner.addView(tv(
            "Sem custódia: a frase de 25 palavras é gerada neste aparelho e nunca é " +
                "enviada a servidor nenhum. O login Google é opcional e serve só para " +
                "o backup criptografado.",
            12.5f, MUTED
        ).apply { gravity = Gravity.CENTER }, lpM(-1, -2, 0, 18, 0, 0))
        content.removeAllViews()
        content.addView(scrollOf(inner))
    }

    private fun createFlow() {
        val dlg = busy("Gerando sua carteira ${wm.network.label}…")
        uiScope.launch {
            try {
                val phrase = wm.createWallet()
                dlg.dismiss()
                showSeed(phrase, isNew = true)
            } catch (e: Exception) {
                dlg.dismiss()
                alert("Erro ao criar carteira", e.message ?: e.toString())
            }
        }
    }

    private fun showSeed(phrase: String, isNew: Boolean) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        navBar.visibility = View.GONE
        val words = phrase.split(" ")
        val inner = col()
        inner.addView(tv(
            if (isNew) "Sua frase de recuperação" else "Frase de recuperação",
            22f, INK, true
        ), lpM(-1, -2, 0, 10, 0, 8))
        inner.addView(tv(
            "Anote as 25 palavras em papel, na ordem, e guarde fora do celular. " +
                "Quem tiver essa frase tem o dinheiro. Nunca fotografe nem envie para ninguém. " +
                "Sem ela, não há recuperação.",
            14f, RED, true
        ), lpM(-1, -2, 0, 0, 0, 16))
        val grid = col()
        var i = 0
        while (i < words.size) {
            val r = row()
            for (j in 0 until 5) {
                if (i + j >= words.size) break
                val cell = tv("${i + j + 1}. ${words[i + j]}", 13.5f, GREEN_TXT, true)
                cell.background = round(SOFT, BORDER, 12f)
                pad(cell, 8, 10, 8, 10)
                cell.gravity = Gravity.CENTER
                r.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    setMargins(dp(3f), dp(3f), dp(3f), dp(3f))
                })
            }
            grid.addView(r)
            i += 5
        }
        inner.addView(grid, lpM(-1, -2, 0, 0, 0, 18))
        if (isNew) {
            inner.addView(tv("Confirme para continuar: digite as palavras nº 3, 11 e 19.",
                14f, GREEN_TXT, true), lpM(-1, -2, 0, 0, 0, 10))
            val c1 = input("Palavra nº 3"); val c2 = input("Palavra nº 11"); val c3 = input("Palavra nº 19")
            inner.addView(c1, lpM(-1, -2, 0, 0, 0, 10))
            inner.addView(c2, lpM(-1, -2, 0, 0, 0, 10))
            inner.addView(c3, lpM(-1, -2, 0, 0, 0, 14))
            inner.addView(primaryBtn("Anotei, confirmar e entrar") {
                val ok = c1.text.toString().trim().lowercase() == words.getOrNull(2) &&
                    c2.text.toString().trim().lowercase() == words.getOrNull(10) &&
                    c3.text.toString().trim().lowercase() == words.getOrNull(18)
                if (ok) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    unlocked = true
                    openAndShowHome()
                    toast("Carteira criada. Sincronizando…")
                } else toast("Palavras não conferem. Confira sua anotação.")
            }, lpM(-1, -2, 0, 0, 0, 12))
        } else {
            inner.addView(primaryBtn("Voltar") {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                showTab("node")
            }, lpM(-1, -2, 0, 0, 0, 12))
        }
        content.removeAllViews()
        content.addView(scrollOf(inner))
    }

    private fun restoreFlow() {
        navBar.visibility = View.GONE
        val inner = col()
        inner.addView(tv("Restaurar carteira", 22f, INK, true), lpM(-1, -2, 0, 10, 0, 8))
        inner.addView(tv(
            "Digite suas 25 palavras, separadas por espaço, na ordem. A restauração " +
                "acontece neste aparelho — a frase nunca é enviada a servidor nenhum.",
            14f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 14))
        val phraseInput = input("palavra1 palavra2 palavra3 …")
        phraseInput.minLines = 4
        phraseInput.gravity = Gravity.TOP
        inner.addView(phraseInput, lpM(-1, -2, 0, 0, 0, 10))
        val heightInput = input(
            "Altura de restauração (opcional, acelera a varredura)",
            InputType.TYPE_CLASS_NUMBER
        )
        inner.addView(heightInput, lpM(-1, -2, 0, 0, 0, 14))
        inner.addView(networkSelector { restoreFlow() }, lpM(-1, -2, 0, 0, 0, 14))
        inner.addView(primaryBtn("Restaurar carteira") {
            val phrase = phraseInput.text.toString()
            val count = phrase.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
            if (count != 25) {
                toast("A frase precisa ter 25 palavras (você digitou $count).")
                return@primaryBtn
            }
            val height = heightInput.text.toString().toLongOrNull() ?: 0L
            val dlg = busy("Restaurando e varrendo a rede ${wm.network.label}…\nIsso pode levar minutos.")
            uiScope.launch {
                try {
                    wm.restoreWallet(phrase, height)
                    dlg.dismiss()
                    unlocked = true
                    openAndShowHome()
                    toast("Carteira restaurada. Sincronizando…")
                } catch (e: Exception) {
                    dlg.dismiss()
                    alert("Erro ao restaurar", e.message ?: e.toString())
                }
            }
        }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Voltar") { showWelcome() }, lpM(-1, -2, 0, 0, 0, 12))
        content.removeAllViews()
        content.addView(scrollOf(inner))
    }

    // ---------- Início / Extrato ----------

    private fun homeScreen(): View {
        val inner = col()
        val head = row()
        head.addView(tv("Umbra XMR", 22f, INK, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(tv(wm.network.label.substringBefore(" ("), 12f, GREEN, true))
        inner.addView(head, lpM(-1, -2, 0, 4, 0, 14))

        val balanceCard = col()
        balanceCard.background = grad(GREEN2, GREEN, 26f)
        pad(balanceCard, 24, 24, 24, 24)
        balanceCard.elevation = dp(4f).toFloat()
        balanceCard.addView(tv("Saldo total", 13f, Color.parseColor("#D9F2E2")))
        balanceCard.addView(tv(WalletManager.formatXmr(wm.balanceTotal()), 30f, Color.WHITE, true),
            lpM(-1, -2, 0, 4, 0, 2))
        val brl = fiatOf(wm.balanceTotal())
        if (brl.isNotBlank()) balanceCard.addView(tv(brl, 14f, Color.parseColor("#D9F2E2")))
        val unlockedAmt = wm.balanceUnlocked()
        balanceCard.addView(tv(
            "Liberado para gastar: ${WalletManager.formatXmr(unlockedAmt)}",
            13f, Color.WHITE
        ), lpM(-1, -2, 0, 10, 0, 0))
        balanceCard.addView(tv(wm.syncState.value, 12f, Color.parseColor("#D9F2E2")),
            lpM(-1, -2, 0, 6, 0, 0))
        inner.addView(balanceCard, lpM(-1, -2, 0, 0, 0, 16))

        val actions = row()
        val acts = listOf(
            "))) \nAproximação" to { showTab("pay") },
            "↑\nEnviar" to { sendScreen() },
            "↓\nReceber" to { receiveScreen() },
            "▦\nQR / endereço" to { receiveScreen() }
        )
        for ((label, action) in acts) {
            val b = tv(label, 12.5f, GREEN, true)
            b.gravity = Gravity.CENTER
            b.background = round(Color.WHITE, BORDER, 18f)
            pad(b, 6, 14, 6, 14)
            b.setOnClickListener { action() }
            actions.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(dp(4f), 0, dp(4f), 0)
            })
        }
        inner.addView(actions, lpM(-1, -2, 0, 0, 0, 6))

        inner.addView(fiatSelector())
        inner.addView(h2("Últimas movimentações"))
        inner.addView(txList(limit = 5))
        inner.addView(riskBanner(), lpM(-1, -2, 0, 16, 0, 0))
        return scrollOf(inner)
    }

    private fun txList(limit: Int): LinearLayout {
        val wrap = col()
        val ledger = wm.ledgerFlow.value
        if (ledger == null) {
            wrap.addView(tv("Sincronizando com o nó… o extrato aparece aqui.",
                14f, MUTED), lpM(-1, -2, 0, 6, 0, 6))
            return wrap
        }
        val txs = ledger.transactions
            .sortedByDescending { it.blockTimestamp ?: java.time.Instant.MAX }
            .take(limit)
        if (txs.isEmpty()) {
            wrap.addView(tv("Nenhuma movimentação ainda. Receba XMR para começar.",
                14f, MUTED), lpM(-1, -2, 0, 6, 0, 6))
            return wrap
        }
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
        for (tx in txs) {
            val incoming = tx.amount.atomicUnits >= 0
            val confs = tx.blockHeight?.let { ledger.checkedAt.height - it + 1 } ?: 0
            val r = row()
            pad(r, 2, 13, 2, 13)
            val left = col()
            left.addView(tv(if (incoming) "Recebido" else "Enviado", 15f, GREEN_TXT, true))
            val whenStr = tx.blockTimestamp?.let { fmt.format(Date.from(it)) }
                ?: "aguardando confirmação"
            left.addView(tv(
                "$whenStr · ${if (confs > 0) "$confs confirmações" else "0 confirmações"}",
                12f, FAINT
            ), lpM(-2, -2, 0, 3, 0, 0))
            left.addView(tv(tx.txId.take(16) + "…", 11f, FAINT), lpM(-2, -2, 0, 2, 0, 0))
            r.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
            val amt = tv(
                (if (incoming) "+" else "") + WalletManager.formatXmr(tx.amount),
                15f, if (incoming) Color.parseColor("#0E8A4A") else GREEN_TXT, true
            )
            amt.gravity = Gravity.END
            r.addView(amt)
            r.setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("txid", tx.txId))
                toast("ID da transação copiado")
            }
            wrap.addView(r)
            val div = View(this)
            div.setBackgroundColor(Color.parseColor("#E9F1EA"))
            wrap.addView(div, LinearLayout.LayoutParams(-1, Math.max(1, dp(1f))))
        }
        return wrap
    }

    private fun stmtScreen(): View {
        val inner = col()
        inner.addView(tv("Extrato", 22f, INK, true), lpM(-1, -2, 0, 4, 0, 6))
        inner.addView(tv(
            "Montado neste aparelho a partir da sua chave de visualização. " +
                "O nó não vê saldo nem histórico. Toque numa transação para copiar o ID.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 10))
        inner.addView(txList(limit = 100))
        return scrollOf(inner)
    }

    // ---------- Enviar / Receber ----------

    private fun sendScreen(prefillAddress: String = "", prefillAmount: String = "", label: String? = null) {
        currentTab = "pay"
        buildNav()
        val inner = col()
        inner.addView(tv("Enviar XMR", 22f, INK, true), lpM(-1, -2, 0, 4, 0, 6))
        if (!label.isNullOrBlank()) {
            inner.addView(tv("Cobrança: $label", 14f, GREEN, true), lpM(-1, -2, 0, 0, 0, 8))
        }
        inner.addView(tv(
            "Liberado para gastar: ${WalletManager.formatXmr(wm.balanceUnlocked())} " +
                "(valores recebidos liberam após 10 blocos, ~20 min)",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 14))
        val addr = input("Endereço Monero do destinatário")
        addr.setText(prefillAddress)
        addr.minLines = 2
        inner.addView(addr, lpM(-1, -2, 0, 0, 0, 12))
        val amount = input(
            "Valor em XMR (ex.: 0,01)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        amount.setText(prefillAmount)
        inner.addView(amount, lpM(-1, -2, 0, 0, 0, 16))
        inner.addView(primaryBtn("Revisar envio") {
            val a = addr.text.toString().trim()
            val v = amount.text.toString().trim()
            if (a.isBlank() || v.isBlank()) {
                toast("Preencha endereço e valor.")
                return@primaryBtn
            }
            val dlg = busy("Montando transação e calculando taxa…")
            uiScope.launch {
                try {
                    val preview = wm.prepareSend(a, v)
                    dlg.dismiss()
                    confirm(
                        "Confirmar envio",
                        "Enviar ${v.replace(",", ".")} XMR para\n${a.take(20)}…${a.takeLast(8)}\n\n" +
                            "Taxa da rede: ${WalletManager.formatXmr(preview.fee)}\n" +
                            "Total debitado: ${WalletManager.formatXmr(preview.total)}\n\n" +
                            "Transação Monero não tem estorno. Confira o endereço.",
                        "Assinar e enviar"
                    ) {
                        authenticate("Confirmar envio", "Assinar transação de $v XMR") {
                            val dlg2 = busy("Assinando e transmitindo à rede…")
                            uiScope.launch {
                                try {
                                    val ok = wm.confirmSend()
                                    dlg2.dismiss()
                                    if (ok) {
                                        alert(
                                            "Enviado ✓",
                                            "Transação transmitida. A 1ª confirmação leva ~2 min " +
                                                "(um bloco). Acompanhe no Extrato."
                                        )
                                        showTab("home")
                                    } else {
                                        alert("Envio não concluído",
                                            "A rede não aceitou a transação. Tente de novo.")
                                    }
                                } catch (e: Exception) {
                                    dlg2.dismiss()
                                    alert("Erro no envio", e.message ?: e.toString())
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    dlg.dismiss()
                    alert("Não foi possível montar a transação", e.message ?: e.toString())
                }
            }
        }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Voltar") { showTab("home") }, lpM(-1, -2, 0, 0, 0, 12))
        content.removeAllViews()
        content.addView(scrollOf(inner))
    }

    private fun receiveScreen() {
        currentTab = "home"
        buildNav()
        val inner = col()
        inner.addView(tv("Receber XMR", 22f, INK, true), lpM(-1, -2, 0, 4, 0, 6))
        inner.addView(tv(
            "Use um subendereço novo para cada recebimento: assim ninguém liga " +
                "seus pagamentos entre si.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 14))
        val addrView = tv(wm.primaryAddress() ?: "—", 13f, GREEN_TXT)
        addrView.setTextIsSelectable(true)
        val qrView = ImageView(this)
        qrView.adjustViewBounds = true
        fun render(address: String) {
            addrView.text = address
            qrView.setImageBitmap(qrBitmap("monero:$address", dp(240f)))
        }
        wm.primaryAddress()?.let { render(it) }
        val c = card()
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(qrView, LinearLayout.LayoutParams(dp(240f), dp(240f)))
        c.addView(addrView, lpM(-1, -2, 0, 14, 0, 0))
        inner.addView(c, lpM(-1, -2, 0, 0, 0, 14))
        inner.addView(primaryBtn("Gerar subendereço novo") {
            val dlg = busy("Gerando subendereço…")
            uiScope.launch {
                try {
                    val sub = wm.newSubAddress()
                    dlg.dismiss()
                    render(sub)
                    toast("Subendereço novo gerado")
                } catch (e: Exception) {
                    dlg.dismiss()
                    alert("Erro", e.message ?: e.toString())
                }
            }
        }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Copiar endereço") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("endereço Monero", addrView.text))
            toast("Endereço copiado")
        }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Compartilhar endereço") {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, addrView.text.toString())
            }
            startActivity(Intent.createChooser(share, "Compartilhar endereço Monero"))
        }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(ghostBtn("Voltar") { showTab("home") }, lpM(-1, -2, 0, 0, 0, 12))
        content.removeAllViews()
        content.addView(scrollOf(inner))
    }

    private fun qrBitmap(text: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) for (y in 0 until size) {
            bmp.setPixel(x, y, if (matrix[x, y]) INK else Color.WHITE)
        }
        return bmp
    }

    // ---------- Pagar por aproximação (NFC celular↔celular) ----------

    private fun payScreen(): View {
        val inner = col()
        inner.addView(tv("Pagar por aproximação", 22f, INK, true), lpM(-1, -2, 0, 4, 0, 6))
        if (nfcAdapter == null) {
            inner.addView(tv("Este aparelho não tem NFC. Use Enviar/Receber com endereço e QR.",
                14f, AMBER, true), lpM(-1, -2, 0, 0, 0, 14))
        } else if (!nfcAdapter!!.isEnabled) {
            inner.addView(tv("NFC desligado. Ative nas configurações do Android para usar aproximação.",
                14f, AMBER, true), lpM(-1, -2, 0, 0, 0, 14))
        }

        val chargeCard = card()
        chargeCard.addView(tv("Cobrar de outro celular", 16f, INK, true), lpM(-1, -2, 0, 0, 0, 8))
        chargeCard.addView(tv(
            "Digite o valor e encoste os celulares: quem paga vê a cobrança e confirma " +
                "com biometria/PIN no aparelho dele. Sem confirmação, nada sai.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 12))
        val chargeAmount = input(
            "Valor da cobrança em XMR",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        )
        chargeCard.addView(chargeAmount, lpM(-1, -2, 0, 0, 0, 12))
        val chargeStatus = tv("", 13f, GREEN, true)
        chargeCard.addView(primaryBtn("Cobrar por aproximação") {
            val v = chargeAmount.text.toString().trim().replace(",", ".")
            if (v.isBlank() || v.toDoubleOrNull() == null || v.toDouble() <= 0) {
                toast("Digite um valor válido em XMR.")
                return@primaryBtn
            }
            val dlg = busy("Gerando endereço de cobrança…")
            uiScope.launch {
                try {
                    val sub = wm.newSubAddress()
                    val charge = NfcCharge(sub, v, "Umbra XMR", NfcCharge.newNonce())
                    UmbraHceService.setCurrentCharge(this@MainActivity, charge.toUri())
                    dlg.dismiss()
                    chargeStatus.text =
                        "📡 Cobrança ativa: $v XMR\nEncoste o outro celular neste (válida por 5 min)."
                } catch (e: Exception) {
                    dlg.dismiss()
                    alert("Erro ao cobrar", e.message ?: e.toString())
                }
            }
        }, lpM(-1, -2, 0, 0, 0, 10))
        chargeCard.addView(chargeStatus, lpM(-1, -2, 0, 0, 0, 8))
        chargeCard.addView(ghostBtn("Cancelar cobrança") {
            UmbraHceService.setCurrentCharge(this, null)
            chargeStatus.text = "Cobrança cancelada."
        })
        inner.addView(chargeCard, lpM(-1, -2, 0, 0, 0, 16))

        val payCard = card()
        payCard.addView(tv("Pagar encostando", 16f, INK, true), lpM(-1, -2, 0, 0, 0, 8))
        payCard.addView(tv(
            "Encoste este celular no de quem está cobrando (ou numa tag de cobrança). " +
                "Você revisa valor e endereço antes de confirmar.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 12))
        val readStatus = tv("", 13f, GREEN, true)
        payCard.addView(primaryBtn("Ler cobrança por aproximação") {
            nfcMode = NfcMode.READ_CHARGE
            enableNfcReader()
            readStatus.text = "📡 Aguardando aproximação… encoste no outro celular ou na tag."
        }, lpM(-1, -2, 0, 0, 0, 10))
        payCard.addView(readStatus)
        inner.addView(payCard, lpM(-1, -2, 0, 0, 0, 16))

        inner.addView(ghostBtn("Enviar digitando endereço") { sendScreen() }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(tv(
            "Aproximação aqui é celular↔celular (ou tag), não funciona em maquininha de cartão comum. " +
                "Validação local é imediata; a 1ª confirmação na rede leva ~2 min e o valor " +
                "recebido libera para gastar após 10 blocos (~20 min).",
            12.5f, MUTED
        ))
        return scrollOf(inner)
    }

    // ---------- Cartão / tag registrada ----------

    private fun cardScreen(): View {
        val inner = col()
        inner.addView(tv("Meu cartão", 22f, INK, true), lpM(-1, -2, 0, 4, 0, 12))
        val uid = prefs.getString("card_uid", null)
        val blocked = prefs.getBoolean("card_blocked", false)
        val limit = prefs.getString("card_limit", "0.05")!!

        val bankCard = col()
        bankCard.background = if (blocked) grad(Color.parseColor("#9AA79D"), Color.parseColor("#6D8073"), 26f)
            else grad(GREEN2, GREEN, 26f)
        pad(bankCard, 24, 22, 24, 22)
        bankCard.elevation = dp(4f).toFloat()
        bankCard.addView(tv("Umbra XMR", 18f, Color.WHITE, true))
        bankCard.addView(tv("▭  cartão / tag NFC", 13f, Color.parseColor("#D9F2E2")),
            lpM(-1, -2, 0, 14, 0, 0))
        bankCard.addView(tv(
            when {
                uid == null -> "Nenhuma tag registrada"
                blocked -> "Bloqueado · tag ${uid.takeLast(8)}"
                else -> "Registrado · ativo · tag ${uid.takeLast(8)}"
            }, 14f, Color.WHITE, true
        ), lpM(-1, -2, 0, 6, 0, 0))
        bankCard.addView(tv("Limite por aproximação: $limit XMR", 13f, Color.parseColor("#D9F2E2")),
            lpM(-1, -2, 0, 4, 0, 0))
        inner.addView(bankCard, lpM(-1, -2, 0, 0, 0, 16))

        inner.addView(tv(
            "A chave nunca vai na tag: ela guarda só o endereço de cobrança. " +
                "Se copiarem a tag, não conseguem gastar nada sem seu celular e sua confirmação.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 14))

        if (uid == null) {
            inner.addView(primaryBtn("Registrar tag / cartão") {
                if (nfcAdapter == null) {
                    toast("Este aparelho não tem NFC.")
                    return@primaryBtn
                }
                nfcMode = NfcMode.REGISTER_TAG
                enableNfcReader()
                toast("Encoste a tag/cartão na parte de trás do celular…")
            }, lpM(-1, -2, 0, 0, 0, 12))
        } else {
            val recv = card()
            recv.addView(tv("Receber com a tag", 16f, INK, true), lpM(-1, -2, 0, 0, 0, 8))
            recv.addView(tv(
                "A tag guarda seu endereço de cobrança: quem for pagar encosta o celular " +
                    "nela e o pagamento abre preenchido. Cuidado com tag trocada por cima da sua.",
                13f, MUTED
            ), lpM(-1, -2, 0, 0, 0, 10))
            recv.addView(ghostBtn("Gravar endereço de cobrança na tag de novo") {
                nfcMode = NfcMode.REGISTER_TAG
                enableNfcReader()
                toast("Encoste a tag para regravar o endereço…")
            })
            inner.addView(recv, lpM(-1, -2, 0, 0, 0, 14))

            val pay = card()
            pay.addView(tv("Pagar com o cartão", 16f, INK, true), lpM(-1, -2, 0, 0, 0, 8))
            pay.addView(tv(
                "A tag só identifica você. O pagamento sai deste celular, depois da sua " +
                    "confirmação com biometria/PIN, respeitando o limite por aproximação.",
                13f, MUTED
            ), lpM(-1, -2, 0, 0, 0, 12))
            val payAddr = input("Endereço de quem vai receber")
            val payAmount = input(
                "Valor em XMR",
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            )
            pay.addView(payAddr, lpM(-1, -2, 0, 0, 0, 10))
            pay.addView(payAmount, lpM(-1, -2, 0, 0, 0, 12))
            pay.addView(primaryBtn("Encostar cartão e pagar") {
                if (blocked) {
                    toast("Cartão bloqueado. Desbloqueie para pagar.")
                    return@primaryBtn
                }
                val v = payAmount.text.toString().trim().replace(",", ".")
                val a = payAddr.text.toString().trim()
                val amountVal = v.toDoubleOrNull()
                if (a.isBlank() || amountVal == null || amountVal <= 0) {
                    toast("Preencha endereço e valor.")
                    return@primaryBtn
                }
                if (amountVal > (limit.toDoubleOrNull() ?: 0.0)) {
                    alert(
                        "Acima do limite do cartão",
                        "O limite por aproximação é $limit XMR. Para valores maiores, " +
                            "use Enviar normalmente ou aumente o limite abaixo."
                    )
                    return@primaryBtn
                }
                pendingCardPayment = NfcCharge(a, v, "Cartão Umbra", NfcCharge.newNonce())
                nfcMode = NfcMode.CARD_ID
                enableNfcReader()
                toast("Encoste seu cartão/tag neste celular para confirmar…")
            })
            inner.addView(pay, lpM(-1, -2, 0, 0, 0, 14))

            inner.addView(h2("Limite por aproximação"))
            val limitsRow = row()
            for (lim in listOf("0.01", "0.05", "0.10", "0.50")) {
                val sel = limit == lim
                val b = tv("$lim XMR", 12.5f, if (sel) Color.WHITE else GREEN, true)
                b.gravity = Gravity.CENTER
                b.background = if (sel) grad(GREEN2, GREEN, 14f)
                    else round(Color.WHITE, Color.parseColor("#D8E8DC"), 14f)
                pad(b, 6, 10, 6, 10)
                b.setOnClickListener {
                    prefs.edit().putString("card_limit", lim).apply()
                    showTab("card")
                }
                limitsRow.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    setMargins(dp(3f), 0, dp(3f), 0)
                })
            }
            inner.addView(limitsRow, lpM(-1, -2, 0, 0, 0, 16))

            if (blocked) {
                inner.addView(primaryBtn("Desbloquear cartão") {
                    authenticate("Desbloquear cartão", "Confirme para reativar a tag") {
                        prefs.edit().putBoolean("card_blocked", false).apply()
                        showTab("card")
                    }
                }, lpM(-1, -2, 0, 0, 0, 12))
            } else {
                inner.addView(ghostBtn("Bloquear / revogar cartão", RED) {
                    confirm(
                        "Bloquear cartão?",
                        "A tag deixa de pagar na hora e vira só um pedaço de plástico. " +
                            "Seus fundos não são afetados.",
                        "Bloquear"
                    ) {
                        prefs.edit().putBoolean("card_blocked", true).apply()
                        showTab("card")
                        toast("Cartão bloqueado")
                    }
                }, lpM(-1, -2, 0, 0, 0, 12))
            }
            inner.addView(ghostBtn("Remover registro da tag", RED) {
                confirm("Remover tag?", "O vínculo com esta tag será apagado deste aparelho.",
                    "Remover") {
                    prefs.edit().remove("card_uid").remove("card_blocked").apply()
                    showTab("card")
                }
            }, lpM(-1, -2, 0, 0, 0, 12))
        }
        return scrollOf(inner)
    }

    private var pendingCardPayment: NfcCharge? = null

    // ---------- leitor NFC ----------

    private fun enableNfcReader() {
        val adapter = nfcAdapter ?: return
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        adapter.enableReaderMode(this, { tag -> onTagDiscovered(tag) }, flags, null)
    }

    private fun onTagDiscovered(tag: Tag) {
        val mode = nfcMode
        uiScope.launch(Dispatchers.IO) {
            try {
                when (mode) {
                    NfcMode.REGISTER_TAG -> registerTag(tag)
                    NfcMode.CARD_ID -> identifyCard(tag)
                    NfcMode.READ_CHARGE -> readCharge(tag)
                    NfcMode.NONE -> { }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    toast("Erro NFC: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun tagUid(tag: Tag): String =
        tag.id.joinToString("") { "%02X".format(it) }

    private suspend fun registerTag(tag: Tag) {
        val uid = tagUid(tag)
        val sub = wm.newSubAddress()
        val charge = NfcCharge(sub, null, "Umbra XMR", NfcCharge.newNonce())
        val message = NdefMessage(arrayOf(NdefRecord.createUri(charge.toUri())))
        var wrote = false
        var writeError: String? = null
        try {
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                if (!ndef.isWritable) throw IllegalStateException("Tag somente leitura")
                if (ndef.maxSize < message.byteArrayLength) {
                    throw IllegalStateException("Tag pequena demais para o endereço")
                }
                ndef.writeNdefMessage(message)
                ndef.close()
                wrote = true
            } else {
                val formatable = NdefFormatable.get(tag)
                    ?: throw IllegalStateException("Tag não suporta NDEF")
                formatable.connect()
                formatable.format(message)
                formatable.close()
                wrote = true
            }
        } catch (e: Exception) {
            writeError = e.message
        }
        withContext(Dispatchers.Main) {
            prefs.edit().putString("card_uid", uid).putBoolean("card_blocked", false).apply()
            nfcMode = NfcMode.NONE
            showTab("card")
            if (wrote) {
                alert(
                    "Tag registrada ✓",
                    "Endereço de cobrança gravado na tag. Quem encostar o celular nela " +
                        "paga para você. A chave nunca foi para a tag."
                )
            } else {
                alert(
                    "Tag vinculada, mas não gravada",
                    "O vínculo foi salvo, mas não consegui gravar o endereço na tag " +
                        "(${writeError ?: "erro desconhecido"}). Receber pela tag não vai " +
                        "funcionar até gravar; pagar com identificação já funciona."
                )
            }
        }
    }

    private suspend fun identifyCard(tag: Tag) {
        val uid = tagUid(tag)
        withContext(Dispatchers.Main) {
            nfcMode = NfcMode.NONE
            val registered = prefs.getString("card_uid", null)
            val blocked = prefs.getBoolean("card_blocked", false)
            val payment = pendingCardPayment
            pendingCardPayment = null
            when {
                blocked -> toast("Cartão bloqueado: pagamento recusado.")
                registered == null || uid != registered ->
                    toast("Tag não reconhecida: pagamento recusado.")
                payment == null -> toast("Cartão reconhecido ✓")
                else -> {
                    authenticate(
                        "Pagar com cartão",
                        "Confirmar ${payment.amountXmr} XMR para ${payment.address.take(12)}…"
                    ) {
                        sendScreen(payment.address, payment.amountXmr ?: "", "Cartão Umbra")
                    }
                }
            }
        }
    }

    private suspend fun readCharge(tag: Tag) {
        // 1) Tag NDEF com URI umbra://pay ou monero:
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            try {
                ndef.connect()
                val msg = ndef.ndefMessage
                ndef.close()
                val text = msg?.records?.firstNotNullOfOrNull { rec ->
                    try { rec.toUri()?.toString() } catch (e: Exception) { null }
                }
                val charge = text?.let { NfcCharge.parseAny(it) }
                if (charge != null) {
                    withContext(Dispatchers.Main) {
                        nfcMode = NfcMode.NONE
                        openCharge(charge)
                    }
                    return
                }
            } catch (e: Exception) {
                // segue para tentar HCE
            }
        }
        // 2) Celular cobrando via HCE (IsoDep + APDU proprietário)
        val iso = IsoDep.get(tag) ?: throw IllegalStateException(
            "Não reconheci a cobrança. Encoste de novo, bem alinhado."
        )
        iso.connect()
        iso.timeout = 5000
        val selectResp = iso.transceive(UmbraAid.selectApdu())
        if (!isOk(selectResp)) {
            iso.close()
            throw IllegalStateException("O outro aparelho não está com cobrança Umbra ativa.")
        }
        val data = mutableListOf<Byte>()
        var offset = 0
        while (true) {
            val resp = iso.transceive(UmbraAid.getChargeApdu(offset))
            if (resp.size < 2) break
            val sw1 = resp[resp.size - 2].toInt() and 0xFF
            val chunk = resp.copyOfRange(0, resp.size - 2)
            data.addAll(chunk.toList())
            offset += chunk.size
            if (sw1 != 0x61) break
        }
        iso.close()
        val text = String(data.toByteArray(), Charsets.UTF_8)
        val charge = NfcCharge.parseAny(text)
            ?: throw IllegalStateException("Cobrança inválida recebida.")
        withContext(Dispatchers.Main) {
            nfcMode = NfcMode.NONE
            openCharge(charge)
        }
    }

    private fun isOk(resp: ByteArray): Boolean =
        resp.size >= 2 &&
            (resp[resp.size - 2].toInt() and 0xFF) == 0x90 &&
            (resp[resp.size - 1].toInt() and 0xFF) == 0x00

    private fun openCharge(charge: NfcCharge) {
        if (wm.wallet == null) {
            toast("Abra sua carteira primeiro para pagar.")
            return
        }
        sendScreen(charge.address, charge.amountXmr ?: "", charge.label)
    }

    private fun handleNfcIntent(intent: Intent?) {
        if (intent?.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
            val uri = intent.data?.toString() ?: return
            val charge = NfcCharge.parseAny(uri) ?: return
            if (wm.wallet != null && unlocked) openCharge(charge)
            else toast("Cobrança recebida: abra a carteira para pagar ${charge.amountXmr ?: ""} XMR")
        }
    }

    // ---------- Nó / configurações / backup ----------

    private fun nodeScreen(): View {
        val inner = col()
        inner.addView(tv("Conexão com a rede", 22f, INK, true), lpM(-1, -2, 0, 4, 0, 6))
        inner.addView(tv(wm.syncState.value, 14f, GREEN, true), lpM(-1, -2, 0, 0, 0, 4))
        inner.addView(tv(
            "Rede: ${wm.network.label} · Nó em uso: ${wm.nodeInUse.value.ifBlank { "—" }}",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 14))

        val officialSel = wm.nodeMode == "official"
        fun nodeOption(title: String, desc: String, selected: Boolean, onClick: () -> Unit): LinearLayout {
            val c = card()
            val head = row()
            head.addView(tv(title, 15f, INK, true), LinearLayout.LayoutParams(0, -2, 1f))
            if (selected) head.addView(tv("● EM USO", 12f, GREEN, true))
            c.addView(head)
            c.addView(tv(desc, 13f, MUTED), lpM(-1, -2, 0, 6, 0, 0))
            c.setOnClickListener { onClick() }
            return c
        }

        inner.addView(nodeOption(
            "Nó oficial (padrão)",
            "Nós públicos conhecidos, com sonda de disponibilidade e troca automática. " +
                "O nó só entrega blocos: não vê chave, saldo nem histórico, e não pode " +
                "gastar nem congelar nada. Ele vê seu IP e horários de conexão.",
            officialSel
        ) {
            wm.nodeMode = "official"
            reconnectWallet()
        }, lpM(-1, -2, 0, 0, 0, 12))

        val customCard = nodeOption(
            "Servidor local / próprio",
            "Seu monerod em casa (PC, Raspberry, servidor), pela rede local, VPN ou Tor. " +
                "Mais privacidade de rede; você cuida da disponibilidade.",
            !officialSel
        ) { }
        val customInput = input("http://192.168.0.10:18081")
        customInput.setText(wm.customNodeUrl)
        customCard.addView(customInput, lpM(-1, -2, 0, 12, 0, 10))
        customCard.addView(primaryBtn("Usar meu servidor") {
            val url = customInput.text.toString().trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                toast("Informe a URL completa, ex.: http://192.168.0.10:18081")
                return@primaryBtn
            }
            wm.customNodeUrl = url
            wm.nodeMode = "custom"
            reconnectWallet()
        })
        inner.addView(customCard, lpM(-1, -2, 0, 0, 0, 12))

        inner.addView(nodeOption(
            "Nó local no aparelho",
            "Indisponível nesta versão: a blockchain podada tem ~105 GB e não cabe na " +
                "maioria dos celulares. Use o nó oficial ou um servidor próprio.",
            false
        ) {
            alert(
                "Nó local no aparelho",
                "Um monerod podado ocupa ~105 GB hoje e cresce todo dia. Por isso o padrão " +
                    "é o nó oficial remoto e a opção soberana é o servidor próprio em casa."
            )
        }, lpM(-1, -2, 0, 0, 0, 16))

        inner.addView(h2("Moeda fiduciária"))
        inner.addView(fiatSelector())
        inner.addView(h2("Segurança"))
        inner.addView(ghostBtn(
            if (Vault.hasPin(this)) "Alterar PIN do app" else "Criar PIN do app"
        ) { setPinFlow() }, lpM(-1, -2, 0, 0, 0, 10))
        if (Vault.hasPin(this)) {
            inner.addView(ghostBtn("Remover PIN do app", RED) {
                authenticate("Remover PIN", "Confirme para remover a trava do app") {
                    Vault.clearPin(this)
                    toast("PIN removido")
                    showTab("node")
                }
            }, lpM(-1, -2, 0, 0, 0, 10))
        }
        inner.addView(ghostBtn("Ver frase de recuperação (25 palavras)") {
            authenticate("Ver frase de recuperação", "Nunca compartilhe esta frase") {
                val phrase = wm.seedPhrase()
                if (phrase == null) {
                    alert("Frase não encontrada",
                        "Esta carteira foi restaurada sem guardar a frase neste aparelho.")
                } else showSeed(phrase, isNew = false)
            }
        }, lpM(-1, -2, 0, 0, 0, 10))

        inner.addView(h2("Backup na conta Google (opcional)"))
        inner.addView(googleBackupSection())

        inner.addView(h2("Zona de perigo"))
        inner.addView(ghostBtn("Apagar carteira deste aparelho", RED) {
            confirm(
                "Apagar carteira?",
                "Isso remove a carteira e a frase guardada NESTE aparelho. Sem a frase " +
                    "anotada em papel (ou backup), o dinheiro se perde para sempre.",
                "Apagar mesmo assim"
            ) {
                authenticate("Apagar carteira", "Confirme a exclusão neste aparelho") {
                    syncJob?.cancel()
                    wm.wipeWallet()
                    unlocked = false
                    showWelcome()
                }
            }
        }, lpM(-1, -2, 0, 0, 0, 12))
        inner.addView(riskBanner(), lpM(-1, -2, 0, 8, 0, 0))
        return scrollOf(inner)
    }

    private fun reconnectWallet() {
        syncJob?.cancel()
        syncJob = null
        wm.closeWallet()
        toast("Reconectando com o novo nó…")
        openAndShowHome()
        showTab("node")
    }

    private fun setPinFlow() {
        val pin1 = input("Novo PIN (4 a 8 dígitos)",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val pin2 = input("Repita o PIN",
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val box = col()
        pad(box, 24, 8, 24, 8)
        box.addView(pin1, lpM(-1, -2, 0, 0, 0, 10))
        box.addView(pin2)
        AlertDialog.Builder(this).setTitle("PIN do app").setView(box)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar") { _, _ ->
                val p = pin1.text.toString()
                when {
                    p.length !in 4..8 || !p.all { it.isDigit() } ->
                        toast("PIN precisa ter 4 a 8 dígitos.")
                    p != pin2.text.toString() -> toast("Os PINs não conferem.")
                    else -> {
                        Vault.setPin(this, p)
                        toast("PIN salvo. Ele será pedido ao abrir o app.")
                        showTab("node")
                    }
                }
            }.show()
    }

    // ---------- Google: login + backup criptografado ----------

    private fun googleSignInClient(): com.google.android.gms.auth.api.signin.GoogleSignInClient {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(GoogleConfig.DRIVE_APPDATA_SCOPE))
            .apply {
                if (GoogleConfig.WEB_CLIENT_ID.isNotBlank()) {
                    requestIdToken(GoogleConfig.WEB_CLIENT_ID)
                    requestServerAuthCode(GoogleConfig.WEB_CLIENT_ID)
                }
            }
            .build()
        return GoogleSignIn.getClient(this, options)
    }

    private fun googleNotConfiguredAlert() {
        alert(
            "Login Google ainda não configurado",
            "Para ativar o backup no Drive faltam as credenciais OAuth do Google Cloud " +
                "no nome do dono do projeto (client ID Android + Web, com o SHA-1 deste app). " +
                "O passo a passo está em GOOGLE-SETUP.md no projeto; depois é só colar o " +
                "client ID Web em GoogleConfig e recompilar.\n\n" +
                "Enquanto isso, sua carteira funciona normalmente sem conta: a frase de " +
                "25 palavras em papel é o backup principal."
        )
    }

    private fun googleBackupSection(): LinearLayout {
        val wrap = col()
        val account = GoogleSignIn.getLastSignedInAccount(this)
        wrap.addView(tv(
            "Opcional e desligado por padrão. O backup sobe criptografado com sua senha " +
                "do cofre: o Google nunca vê chave, frase nem saldo. A frase em papel " +
                "continua sendo o backup principal.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 12))
        if (!GoogleConfig.isConfigured()) {
            wrap.addView(ghostBtn("Entrar com Google") { googleNotConfiguredAlert() },
                lpM(-1, -2, 0, 0, 0, 10))
            wrap.addView(tv(
                "Status: aguardando credenciais OAuth (ver GOOGLE-SETUP.md). " +
                    "Nenhum login é simulado.",
                12.5f, AMBER, true
            ))
            return wrap
        }
        if (account == null) {
            wrap.addView(primaryBtn("Entrar com Google") {
                startActivityForResult(googleSignInClient().signInIntent, RC_GOOGLE_SIGN_IN)
            }, lpM(-1, -2, 0, 0, 0, 10))
        } else {
            wrap.addView(tv("Conectado: ${account.email ?: "conta Google"}", 14f, GREEN, true),
                lpM(-1, -2, 0, 0, 0, 10))
            wrap.addView(primaryBtn("Salvar backup criptografado no Drive") {
                vaultPasswordDialog("Senha do cofre", confirm = true) { password ->
                    googleBackupUpload(account, password)
                }
            }, lpM(-1, -2, 0, 0, 0, 10))
            wrap.addView(ghostBtn("Apagar backup do Drive", RED) {
                confirm("Apagar backup?", "O arquivo cifrado será removido do seu Drive. " +
                    "A carteira e a frase não são afetadas.", "Apagar") {
                    googleBackupDelete(account)
                }
            }, lpM(-1, -2, 0, 0, 0, 10))
            wrap.addView(ghostBtn("Desconectar conta Google") {
                googleSignInClient().signOut().addOnCompleteListener {
                    toast("Conta desconectada")
                    showTab("node")
                }
            }, lpM(-1, -2, 0, 0, 0, 10))
        }
        return wrap
    }

    private fun vaultPasswordDialog(
        title: String,
        confirm: Boolean,
        onOk: (String) -> Unit
    ) {
        val box = col()
        pad(box, 24, 8, 24, 8)
        box.addView(tv(
            "Esta senha cifra o backup. Sem ela (e sem a frase), ninguém recupera. " +
                "Use uma senha forte, diferente da do Google.",
            13f, MUTED
        ), lpM(-1, -2, 0, 0, 0, 10))
        val p1 = input("Senha do cofre",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        box.addView(p1, lpM(-1, -2, 0, 0, 0, 10))
        var p2: EditText? = null
        if (confirm) {
            p2 = input("Repita a senha do cofre",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            box.addView(p2)
        }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Continuar") { _, _ ->
                val pw = p1.text.toString()
                when {
                    pw.length < 10 -> toast("Senha do cofre precisa de pelo menos 10 caracteres.")
                    confirm && pw != p2?.text.toString() -> toast("As senhas não conferem.")
                    else -> onOk(pw)
                }
            }.show()
    }

    private suspend fun googleAccessToken(account: GoogleSignInAccount): String =
        withContext(Dispatchers.IO) {
            val acc = account.account
                ?: throw IllegalStateException("Conta Google sem identificador")
            GoogleAuthUtil.getToken(
                this@MainActivity, acc,
                "oauth2:${GoogleConfig.DRIVE_APPDATA_SCOPE}"
            )
        }

    private fun googleBackupUpload(account: GoogleSignInAccount, vaultPassword: String) {
        val phrase = wm.seedPhrase()
        if (phrase == null) {
            alert("Sem frase neste aparelho",
                "Não há frase guardada para fazer backup. Anote a frase em papel.")
            return
        }
        val dlg = busy("Cifrando e enviando backup ao Drive…")
        uiScope.launch {
            try {
                val payload = org.json.JSONObject()
                    .put("app", "umbra-xmr")
                    .put("network", wm.network.name)
                    .put("address", wm.primaryAddress() ?: "")
                    .put("seed_phrase", phrase)
                    .put("created_at", System.currentTimeMillis())
                    .toString()
                val encrypted = withContext(Dispatchers.Default) {
                    Vault.encryptBackup(payload, vaultPassword)
                }
                val token = googleAccessToken(account)
                val whenStr = withContext(Dispatchers.IO) {
                    DriveBackupClient(token).uploadBackup(encrypted)
                }
                dlg.dismiss()
                alert("Backup salvo ✓",
                    "Backup criptografado salvo no seu Google Drive" +
                        (if (whenStr.isNotBlank()) " ($whenStr)" else "") +
                        ". Guarde a senha do cofre: sem ela o arquivo não abre.")
            } catch (e: Exception) {
                dlg.dismiss()
                alert("Erro no backup", e.message ?: e.toString())
            }
        }
    }

    private fun googleBackupDelete(account: GoogleSignInAccount) {
        val dlg = busy("Apagando backup do Drive…")
        uiScope.launch {
            try {
                val token = googleAccessToken(account)
                val deleted = withContext(Dispatchers.IO) {
                    DriveBackupClient(token).deleteBackup()
                }
                dlg.dismiss()
                toast(if (deleted) "Backup apagado do Drive" else "Nenhum backup encontrado")
            } catch (e: Exception) {
                dlg.dismiss()
                alert("Erro ao apagar backup", e.message ?: e.toString())
            }
        }
    }

    private fun googleRestoreFlow() {
        if (!GoogleConfig.isConfigured()) {
            googleNotConfiguredAlert()
            return
        }
        val account = GoogleSignIn.getLastSignedInAccount(this)
        if (account == null) {
            startActivityForResult(googleSignInClient().signInIntent, RC_GOOGLE_RESTORE)
        } else {
            googleRestoreDownload(account)
        }
    }

    private fun googleRestoreDownload(account: GoogleSignInAccount) {
        vaultPasswordDialog("Senha do cofre", confirm = false) { password ->
            val dlg = busy("Baixando e abrindo o backup criptografado…")
            uiScope.launch {
                try {
                    val token = googleAccessToken(account)
                    val encrypted = withContext(Dispatchers.IO) {
                        DriveBackupClient(token).downloadBackup()
                    } ?: throw IllegalStateException(
                        "Nenhum backup Umbra encontrado nesta conta Google."
                    )
                    val payload = withContext(Dispatchers.Default) {
                        Vault.decryptBackup(encrypted, password)
                    }
                    val json = org.json.JSONObject(payload)
                    val phrase = json.getString("seed_phrase")
                    val netName = json.optString("network", wm.network.name)
                    wm.network = WalletManager.Net.valueOf(netName)
                    wm.restoreWallet(phrase, 0)
                    dlg.dismiss()
                    unlocked = true
                    openAndShowHome()
                    toast("Carteira restaurada do backup Google ✓")
                } catch (e: Exception) {
                    dlg.dismiss()
                    alert(
                        "Erro ao restaurar do Google",
                        (e.message ?: e.toString()) +
                            "\n\nSenha do cofre errada também causa este erro."
                    )
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_GOOGLE_SIGN_IN || requestCode == RC_GOOGLE_RESTORE) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            try {
                val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
                if (requestCode == RC_GOOGLE_RESTORE) {
                    googleRestoreDownload(account)
                } else {
                    toast("Conta Google conectada: ${account.email ?: ""}")
                    showTab("node")
                }
            } catch (e: Exception) {
                alert("Login Google não concluído", e.message ?: e.toString())
            }
        }
    }
}
