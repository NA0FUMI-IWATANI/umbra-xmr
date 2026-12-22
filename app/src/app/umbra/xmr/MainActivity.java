package app.umbra.xmr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Umbra XMR — Fase 1: visual navegável.
 * Protótipo sem carteira real: nenhum fundo, nenhuma chave, dados fictícios de exemplo.
 */
public class MainActivity extends Activity {

    // Paleta clean verde/branco (igual ao protótipo HTML aprovado)
    static final int BG = Color.parseColor("#FBFDFB");
    static final int INK = Color.parseColor("#0D3B24");
    static final int GREEN = Color.parseColor("#0B6B3A");
    static final int GREEN2 = Color.parseColor("#12A058");
    static final int GREEN_TXT = Color.parseColor("#173D29");
    static final int MUTED = Color.parseColor("#6D8073");
    static final int FAINT = Color.parseColor("#8A9A8F");
    static final int BORDER = Color.parseColor("#E4EFE6");
    static final int SOFT = Color.parseColor("#F2F8F3");
    static final int SOFT2 = Color.parseColor("#EAF4EC");
    static final int AMBER = Color.parseColor("#B7791F");
    static final int RED = Color.parseColor("#B3261E");

    FrameLayout content;
    LinearLayout navBar;
    LinearLayout headerView;
    final List<View> screens = new ArrayList<>();
    final List<TextView> navBtns = new ArrayList<>();
    String[] navIds = {"home", "stmt", "nfc", "card", "node"};

    // Estado da simulação
    int nfcStage = 0;
    TextView nfcIcon, nfcTitle, nfcSub, nfcBtn;
    LinearLayout nfcSteps, nfcBill;
    int nodeSel = 0; // 0 oficial, 1 servidor, 2 local
    TextView nodeState, nodeInUse, homePill;
    final List<LinearLayout> nodeOpts = new ArrayList<>();
    boolean cardBlocked = false;
    int limitIdx = 1;
    final String[] limits = {
        "0,01 XMR (≈ R$ 19,38)", "0,05 XMR (≈ R$ 96,89)",
        "0,10 XMR (≈ R$ 193,78)", "Sem limite (não recomendado)"};
    LinearLayout bankCard, cardRecv, cardPay;
    TextView cardStatus, cardLimit, cardBlockBtn, tabRecv, tabPay;

    // Onboarding / backup (simulação)
    final String[] seedExample = {
        "rio", "janela", "pedra", "vento", "caderno",
        "lua", "ponte", "areia", "fogo", "estrada",
        "nuvem", "chave", "campo", "vidro", "tigre",
        "papel", "oceano", "folha", "ferro", "sino",
        "praia", "torre", "uva", "zebra", "exemplo"};
    EditText confirm1, confirm2, confirm3, restoreInput;
    boolean googleConnected = false;
    boolean backupOn = false;
    String backupWhen = "";
    LinearLayout backupBody;
    LinearLayout restoreGoogleBody;
    boolean restoreGoogleConnected = false;

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    GradientDrawable round(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    GradientDrawable grad(int c1, int c2, float radius) {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(dp(radius));
        return g;
    }

    TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.25f);
        return t;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    LinearLayout.LayoutParams lpM(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    void pad(View v, int l, int t, int r, int b) {
        v.setPadding(dp(l), dp(t), dp(r), dp(b));
    }

    LinearLayout card() {
        LinearLayout c = col();
        c.setBackground(round(Color.WHITE, BORDER, 24));
        pad(c, 22, 22, 22, 22);
        c.setElevation(dp(2));
        return c;
    }

    TextView primaryBtn(String s) {
        TextView b = tv(s, 16, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(grad(GREEN2, GREEN, 18));
        pad(b, 16, 16, 16, 16);
        b.setElevation(dp(3));
        return b;
    }

    TextView ghostBtn(String s, int color) {
        TextView b = tv(s, 15, color, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(Color.WHITE, Color.parseColor("#D8E8DC"), 18));
        pad(b, 16, 15, 16, 15);
        return b;
    }

    TextView h2(String s) {
        TextView t = tv(s, 18, INK, true);
        t.setLayoutParams(lpM(-1, -2, 0, 22, 0, 8));
        return t;
    }

    // Linha de movimentação (extrato)
    View txRow(String who, String when, String amt, String sub, boolean incoming, String pend) {
        LinearLayout r = row();
        pad(r, 2, 14, 2, 14);
        LinearLayout left = col();
        left.addView(tv(who, 15, GREEN_TXT, true));
        TextView w = tv(when, 12, FAINT, false);
        w.setLayoutParams(lpM(-2, -2, 0, 3, 0, 0));
        left.addView(w);
        r.addView(left, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout right = col();
        right.setGravity(Gravity.END);
        TextView a = tv(amt, 15, incoming ? Color.parseColor("#0E8A4A") : GREEN_TXT, true);
        a.setGravity(Gravity.END);
        right.addView(a);
        if (pend != null) {
            TextView p = tv(pend, 11, AMBER, true);
            p.setGravity(Gravity.END);
            right.addView(p);
        } else if (sub != null) {
            TextView s2 = tv(sub, 12, FAINT, false);
            s2.setGravity(Gravity.END);
            right.addView(s2);
        }
        r.addView(right);
        LinearLayout wrap = col();
        wrap.addView(r);
        View div = new View(this);
        div.setBackgroundColor(Color.parseColor("#E9F1EA"));
        wrap.addView(div, lp(-1, Math.max(1, dp(1))));
        return wrap;
    }

    View infoRow(String k, String v) {
        LinearLayout r = row();
        pad(r, 2, 13, 2, 13);
        r.addView(tv(k, 14, GREEN_TXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView val = tv(v, 14, INK, true);
        val.setGravity(Gravity.END);
        r.addView(val);
        LinearLayout wrap = col();
        wrap.addView(r);
        View div = new View(this);
        div.setBackgroundColor(Color.parseColor("#E9F1EA"));
        wrap.addView(div, lp(-1, Math.max(1, dp(1))));
        return wrap;
    }

    ScrollView screen(LinearLayout body) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        pad(body, 24, 6, 24, 28);
        sv.addView(body, new FrameLayout.LayoutParams(-1, -2));
        sv.setVisibility(View.GONE);
        return sv;
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout root = col();
        root.setBackgroundColor(BG);

        // Faixa de protótipo
        TextView demo = tv("PROTÓTIPO — dados fictícios de exemplo, sem fundos reais", 12, Color.WHITE, true);
        demo.setGravity(Gravity.CENTER);
        demo.setBackgroundColor(GREEN);
        pad(demo, 8, 7, 8, 7);
        root.addView(demo, lp(-1, -2));

        // Cabeçalho
        LinearLayout header = row();
        headerView = header;
        pad(header, 24, 20, 24, 4);
        LinearLayout logoBox = col();
        TextView logo = tv("Umbra XMR", 23, INK, true);
        logoBox.addView(logo);
        logoBox.addView(tv("nome provisório · sem custódia", 11, FAINT, false));
        header.addView(logoBox, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView avatar = tv("N", 17, Color.parseColor("#0B5C33"), true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(grad(Color.parseColor("#CDEED9"), Color.parseColor("#7FD6A4"), 99));
        avatar.setOnClickListener(v -> go(11));
        header.addView(avatar, lp(dp(42), dp(42)));
        root.addView(header, lp(-1, -2));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        screens.add(buildHome());
        screens.add(buildStmt());
        screens.add(buildNfc());
        screens.add(buildCard());
        screens.add(buildNode());
        screens.add(buildSend());
        screens.add(buildRecv());
        screens.add(buildWelcome());
        screens.add(buildCreateSeed());
        screens.add(buildConfirmSeed());
        screens.add(buildRestore());
        screens.add(buildBackup());
        screens.add(buildRestoreGoogle());
        for (View s : screens) content.addView(s, new FrameLayout.LayoutParams(-1, -1));

        // Navegação principal
        navBar = row();
        navBar.setBackgroundColor(Color.WHITE);
        pad(navBar, 2, 8, 2, 12);
        navBar.setElevation(dp(6));
        String[][] nav = {{"⌂", "Início"}, {"☰", "Extrato"}, {"📳", "Pagar"}, {"💳", "Cartão"}, {"⬢", "Nó"}};
        for (int i = 0; i < nav.length; i++) {
            final int idx = i;
            TextView b = tv(nav[i][0] + "\n" + nav[i][1], 12, FAINT, false);
            b.setGravity(Gravity.CENTER);
            b.setLineSpacing(0, 1.15f);
            b.setOnClickListener(v -> go(idx));
            navBtns.add(b);
            navBar.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(navBar, lp(-1, -2));

        setContentView(root);
        go(7);
    }

    void go(int idx) {
        boolean onboarding = (idx >= 7 && idx <= 10) || idx == 12;
        if (navBar != null) navBar.setVisibility(onboarding ? View.GONE : View.VISIBLE);
        if (headerView != null) headerView.setVisibility(onboarding ? View.GONE : View.VISIBLE);
        for (int i = 0; i < screens.size(); i++)
            screens.get(i).setVisibility(i == idx ? View.VISIBLE : View.GONE);
        for (int i = 0; i < navBtns.size(); i++) {
            TextView b = navBtns.get(i);
            b.setTextColor(i == idx ? GREEN : FAINT);
            b.setTypeface(i == idx ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    // ---------- INÍCIO ----------
    View buildHome() {
        LinearLayout b = col();

        LinearLayout hero = col();
        hero.setBackground(grad(Color.parseColor("#0E7A44"), Color.parseColor("#0A5C33"), 24));
        pad(hero, 24, 24, 24, 24);
        hero.setElevation(dp(4));
        hero.addView(tv("Saldo disponível", 13, Color.parseColor("#BFE8D0"), false));
        TextView bal = tv("2,4831 XMR", 38, Color.WHITE, true);
        bal.setLayoutParams(lpM(-2, -2, 0, 6, 0, 2));
        hero.addView(bal);
        hero.addView(tv("≈ R$ 4.812,55 (cotação de exemplo)", 15, Color.parseColor("#DCF5E6"), false));
        homePill = tv("● Nó oficial conectado · bloco 3.828.935", 12, Color.parseColor("#EAFFF2"), true);
        homePill.setBackground(round(Color.parseColor("#2E8F5B"), Color.parseColor("#4CA877"), 99));
        pad(homePill, 11, 5, 11, 5);
        LinearLayout pillRow = row();
        pillRow.addView(homePill, lpM(-2, -2, 0, 14, 0, 0));
        hero.addView(pillRow);
        b.addView(hero, lpM(-1, -2, 0, 12, 0, 0));

        // Ações
        LinearLayout actions = row();
        actions.setLayoutParams(lpM(-1, -2, 0, 18, 0, 4));
        String[][] acts = {{"📳", "Aproximação"}, {"↗", "Enviar"}, {"⬇", "Receber"}, {"▦", "QR Code"}};
        int[] dest = {2, 5, 6, 6};
        for (int i = 0; i < acts.length; i++) {
            final int d = dest[i];
            TextView a = tv(acts[i][0] + "\n" + acts[i][1], 12, i == 0 ? Color.WHITE : GREEN_TXT, i == 0);
            a.setGravity(Gravity.CENTER);
            a.setLineSpacing(0, 1.3f);
            a.setBackground(i == 0 ? grad(GREEN2, GREEN, 18)
                                   : round(Color.WHITE, BORDER, 18));
            pad(a, 4, 15, 4, 15);
            a.setElevation(dp(2));
            a.setOnClickListener(v -> go(d));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) p.setMargins(dp(10), 0, 0, 0);
            actions.addView(a, p);
        }
        b.addView(actions);

        b.addView(h2("Últimas movimentações"));
        b.addView(txRow("Pagamento por aproximação", "Hoje, 11:32 · validado no seu aparelho",
            "−0,0412 XMR", "≈ R$ 79,85", false, null));
        b.addView(txRow("Recebido", "Ontem, 18:04 · 10 confirmações",
            "+0,5000 XMR", "≈ R$ 968,90", true, null));
        b.addView(txRow("Recebido", "Hoje, 11:40 · aguardando confirmações",
            "+0,1200 XMR", null, true, "⏳ 3/10 blocos · libera em ~14 min"));

        TextView backupBtn = ghostBtn("☁ Backup na conta Google (opcional)", Color.parseColor("#0B5C33"));
        backupBtn.setLayoutParams(lpM(-1, -2, 0, 20, 0, 0));
        backupBtn.setOnClickListener(v -> go(11));
        b.addView(backupBtn);

        TextView note = tv("Protótipo: visual navegável, ainda sem carteira real. "
            + "Nenhum valor aqui é de verdade.", 13, MUTED, false);
        note.setLayoutParams(lpM(-1, -2, 0, 20, 0, 0));
        b.addView(note);
        return screen(b);
    }

    // ---------- EXTRATO ----------
    View buildStmt() {
        LinearLayout b = col();
        b.addView(h2("Extrato"));
        b.addView(tv("Só você vê isto: o extrato é montado no seu celular, a partir da sua "
            + "chave de visualização. Nenhum servidor guarda seu histórico.", 14, MUTED, false));
        LinearLayout list = col();
        list.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        list.addView(txRow("Aproximação — Padaria (exemplo)", "Hoje, 11:32 · taxa 0,000032 XMR",
            "−0,0412 XMR", "≈ R$ 79,85", false, null));
        list.addView(txRow("Recebido via QR", "Hoje, 11:40 · 3/10 confirmações",
            "+0,1200 XMR", "≈ R$ 232,54", true, null));
        list.addView(txRow("Recebido", "Ontem, 18:04 · confirmado",
            "+0,5000 XMR", "≈ R$ 968,90", true, null));
        list.addView(txRow("Enviado", "Segunda, 09:15 · confirmado",
            "−1,2000 XMR", "≈ R$ 2.325,36", false, null));
        b.addView(list);
        return screen(b);
    }

    // ---------- PAGAR / NFC ----------
    View buildNfc() {
        LinearLayout b = col();
        nfcIcon = tv("📳", 72, INK, false);
        nfcIcon.setGravity(Gravity.CENTER);
        nfcIcon.setLayoutParams(lpM(-1, -2, 0, 28, 0, 8));
        b.addView(nfcIcon);
        nfcTitle = tv("Aproxime do outro celular", 20, INK, true);
        nfcTitle.setGravity(Gravity.CENTER);
        b.addView(nfcTitle);
        nfcSub = tv("Encoste a parte de trás dos aparelhos.\nA cobrança chega por NFC, sem internet entre vocês.",
            14, MUTED, false);
        nfcSub.setGravity(Gravity.CENTER);
        nfcSub.setLayoutParams(lpM(-1, -2, 0, 8, 0, 0));
        b.addView(nfcSub);

        nfcSteps = col();
        nfcSteps.setLayoutParams(lpM(-1, -2, 0, 20, 0, 0));
        b.addView(nfcSteps);

        nfcBill = card();
        nfcBill.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView bl = tv("Cobrança recebida (exemplo)", 13, FAINT, false);
        bl.setGravity(Gravity.CENTER);
        nfcBill.addView(bl);
        TextView bv = tv("0,0412 XMR", 30, INK, true);
        bv.setGravity(Gravity.CENTER);
        nfcBill.addView(bv);
        TextView bb = tv("≈ R$ 79,85 · Padaria (exemplo)", 15, MUTED, false);
        bb.setGravity(Gravity.CENTER);
        nfcBill.addView(bb);
        nfcBill.setVisibility(View.GONE);
        nfcBill.setLayoutParams(lpM(-1, -2, 0, 16, 0, 0));
        b.addView(nfcBill);

        nfcBtn = primaryBtn("Simular aproximação");
        nfcBtn.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
        nfcBtn.setOnClickListener(v -> nfcNext());
        b.addView(nfcBtn);
        TextView reset = ghostBtn("Recomeçar simulação", Color.parseColor("#0B5C33"));
        reset.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        reset.setOnClickListener(v -> nfcReset());
        b.addView(reset);

        nfcReset();
        return screen(b);
    }

    final String[] stepLabels = {
        "Cobrança recebida por aproximação",
        "Você confere valor e confirma com biometria",
        "Transação assinada no seu aparelho",
        "Validada no seu aparelho e enviada à rede",
        "Confirmação no próximo bloco (~2 min)"};

    void renderSteps() {
        nfcSteps.removeAllViews();
        for (int i = 0; i < stepLabels.length; i++) {
            boolean done = i < nfcStage;
            boolean now = i == nfcStage;
            LinearLayout r = row();
            pad(r, 0, 8, 0, 8);
            TextView dot = tv(done ? "✓" : String.valueOf(i + 1), 13,
                done || now ? GREEN : FAINT, done || now);
            dot.setGravity(Gravity.CENTER);
            dot.setBackground(round(done ? Color.parseColor("#E2F6E9")
                    : now ? Color.parseColor("#EAF9F0") : Color.WHITE,
                done ? Color.parseColor("#57C785") : now ? GREEN2 : Color.parseColor("#D8E8DC"), 99));
            r.addView(dot, lp(dp(28), dp(28)));
            TextView lab = tv(stepLabels[i], 14,
                done ? GREEN_TXT : now ? GREEN : Color.parseColor("#9DB0A2"), now);
            lab.setLayoutParams(lpM(0, -2, 12, 0, 0, 0));
            r.addView(lab, new LinearLayout.LayoutParams(0, -2, 1f));
            nfcSteps.addView(r);
        }
    }

    void nfcNext() {
        String[][] stages = {
            {"Cobrança recebida", "Confira o valor. Nada foi pago ainda.", "Confirmar com biometria 👆"},
            {"Biometria confirmada", "Assinando a transação no seu aparelho…", "Assinar e enviar"},
            {"Validando no seu aparelho…",
             "Sua carteira confere a transação localmente e a envia à rede pelo nó oficial.", "Continuar"},
            {"Pagamento enviado ✓",
             "Validado localmente na hora. A confirmação final entra no próximo bloco (~2 min) "
             + "e o valor libera para o recebedor em ~20 min (10 blocos).", "Voltar ao início"}};
        if (nfcStage >= stages.length) { nfcReset(); go(0); return; }
        String[] st = stages[nfcStage];
        nfcTitle.setText(st[0]);
        nfcSub.setText(st[1]);
        nfcBtn.setText(st[2]);
        if (nfcStage == 0) nfcBill.setVisibility(View.VISIBLE);
        if (nfcStage == stages.length - 1) nfcIcon.setText("✅");
        nfcStage++;
        renderSteps();
    }

    void nfcReset() {
        nfcStage = 0;
        if (nfcTitle == null) return;
        nfcTitle.setText("Aproxime do outro celular");
        nfcSub.setText("Encoste a parte de trás dos aparelhos.\nA cobrança chega por NFC, sem internet entre vocês.");
        nfcBtn.setText("Simular aproximação");
        nfcBill.setVisibility(View.GONE);
        nfcIcon.setText("📳");
        renderSteps();
    }

    // ---------- CARTÃO ----------
    View buildCard() {
        LinearLayout b = col();
        b.addView(h2("Meu cartão"));
        b.addView(tv("Tag/cartão NFC registrado na sua carteira — para receber e para pagar "
            + "por aproximação. A chave nunca vai na tag: ela só identifica você.", 14, MUTED, false));

        bankCard = col();
        bankCard.setBackground(grad(Color.parseColor("#0E7A44"), Color.parseColor("#083D23"), 24));
        pad(bankCard, 24, 24, 24, 24);
        bankCard.setElevation(dp(5));
        bankCard.setLayoutParams(lpM(-1, -2, 0, 16, 0, 0));
        LinearLayout brandRow = row();
        brandRow.addView(tv("Umbra XMR", 19, Color.WHITE, true),
            new LinearLayout.LayoutParams(0, -2, 1f));
        brandRow.addView(tv("📳", 22, Color.WHITE, false));
        bankCard.addView(brandRow);
        View chip = new View(this);
        chip.setBackground(grad(Color.parseColor("#F4E7B8"), Color.parseColor("#D9BD6A"), 7));
        chip.setLayoutParams(lpM(dp(42), dp(30), 0, 22, 0, 14));
        bankCard.addView(chip);
        TextView num = tv("•••• •••• •••• 0042", 16, Color.WHITE, false);
        num.setTypeface(Typeface.MONOSPACE);
        bankCard.addView(num);
        LinearLayout meta = row();
        meta.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        meta.addView(tv("NAOFUMI (exemplo)", 12, Color.parseColor("#CDEED9"), false),
            new LinearLayout.LayoutParams(0, -2, 1f));
        cardStatus = tv("● Registrado · ativo", 12, Color.parseColor("#CDEED9"), true);
        meta.addView(cardStatus);
        bankCard.addView(meta);
        b.addView(bankCard);

        // Segmentado receber/pagar
        LinearLayout seg = row();
        seg.setBackground(round(SOFT2, 0, 16));
        pad(seg, 5, 5, 5, 5);
        seg.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        tabRecv = tv("⬇ Receber com a tag", 14, GREEN, true);
        tabRecv.setGravity(Gravity.CENTER);
        pad(tabRecv, 6, 12, 6, 12);
        tabPay = tv("📳 Pagar com o cartão", 14, Color.parseColor("#5B7263"), true);
        tabPay.setGravity(Gravity.CENTER);
        pad(tabPay, 6, 12, 6, 12);
        tabRecv.setOnClickListener(v -> cardTab(true));
        tabPay.setOnClickListener(v -> cardTab(false));
        seg.addView(tabRecv, new LinearLayout.LayoutParams(0, -2, 1f));
        seg.addView(tabPay, new LinearLayout.LayoutParams(0, -2, 1f));
        b.addView(seg);

        cardRecv = col();
        cardRecv.addView(tv("A tag guarda seu endereço de cobrança. Quem for te pagar encosta "
            + "o celular nela e o app abre já com seu endereço — a pessoa só confirma o valor. "
            + "Ideal pra balcão, feira e entregas, sem mostrar seu celular.", 14, MUTED, false));
        cardRecv.addView(infoRow("Endereço da tag", "subendereço dedicado"));
        cardRecv.addView(infoRow("Último recebimento pela tag", "+0,1200 XMR (exemplo)"));
        TextView gravar = ghostBtn("Gravar endereço em nova tag", Color.parseColor("#0B5C33"));
        gravar.setLayoutParams(lpM(-1, -2, 0, 16, 0, 0));
        gravar.setOnClickListener(v -> alert("Protótipo",
            "Encoste uma tag NFC para gravar o endereço de cobrança (simulação)."));
        cardRecv.addView(gravar);
        cardRecv.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        b.addView(cardRecv);

        cardPay = col();
        cardPay.addView(tv("Encostou o cartão em quem está cobrando, chega uma confirmação no "
            + "seu celular com valor e cobrador. Só paga depois da sua biometria — se copiarem "
            + "a tag, sem seu celular ela não paga nada.", 14, MUTED, false));
        cardPay.addView(infoRow("Confirmação", "Biometria no seu celular"));
        LinearLayout limRow = row();
        pad(limRow, 2, 13, 2, 13);
        limRow.addView(tv("Limite por aproximação", 14, GREEN_TXT, false),
            new LinearLayout.LayoutParams(0, -2, 1f));
        cardLimit = tv(limits[limitIdx], 14, INK, true);
        cardLimit.setGravity(Gravity.END);
        limRow.addView(cardLimit);
        cardPay.addView(limRow);
        TextView altLim = ghostBtn("Alterar limite por aproximação", Color.parseColor("#0B5C33"));
        altLim.setLayoutParams(lpM(-1, -2, 0, 16, 0, 0));
        altLim.setOnClickListener(v -> {
            limitIdx = (limitIdx + 1) % limits.length;
            cardLimit.setText(limits[limitIdx]);
        });
        cardPay.addView(altLim);
        cardPay.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        cardPay.setVisibility(View.GONE);
        b.addView(cardPay);

        cardBlockBtn = ghostBtn("Bloquear / revogar cartão", RED);
        cardBlockBtn.setBackground(round(Color.WHITE, Color.parseColor("#F0D2CF"), 18));
        cardBlockBtn.setLayoutParams(lpM(-1, -2, 0, 20, 0, 0));
        cardBlockBtn.setOnClickListener(v -> toggleBlock());
        b.addView(cardBlockBtn);

        TextView note = tv("Perdeu a tag? Revogar invalida o vínculo na hora e a tag vira só "
            + "plástico — seu dinheiro continua na sua chave, no seu celular. Cartão com chip "
            + "seguro que paga sozinho é uma evolução futura (ver arquitetura).", 13, MUTED, false);
        note.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        b.addView(note);

        cardTab(true);
        return screen(b);
    }

    void cardTab(boolean recv) {
        tabRecv.setBackground(recv ? round(Color.WHITE, 0, 12) : null);
        tabRecv.setTextColor(recv ? GREEN : Color.parseColor("#5B7263"));
        tabPay.setBackground(!recv ? round(Color.WHITE, 0, 12) : null);
        tabPay.setTextColor(!recv ? GREEN : Color.parseColor("#5B7263"));
        cardRecv.setVisibility(recv ? View.VISIBLE : View.GONE);
        cardPay.setVisibility(!recv ? View.VISIBLE : View.GONE);
    }

    void toggleBlock() {
        cardBlocked = !cardBlocked;
        bankCard.setBackground(cardBlocked
            ? grad(Color.parseColor("#6B7A6F"), Color.parseColor("#3E4A42"), 24)
            : grad(Color.parseColor("#0E7A44"), Color.parseColor("#083D23"), 24));
        bankCard.setAlpha(cardBlocked ? 0.8f : 1f);
        cardStatus.setText(cardBlocked ? "⛔ Bloqueado / revogado" : "● Registrado · ativo");
        cardBlockBtn.setText(cardBlocked ? "Desbloquear cartão (simulação)"
                                         : "Bloquear / revogar cartão");
    }

    // ---------- NÓ ----------
    View buildNode() {
        LinearLayout b = col();
        b.addView(h2("Conexão com a rede"));

        LinearLayout c = card();
        c.addView(tv("Estado", 13, FAINT, false));
        nodeState = tv("Nó oficial conectado ●", 24, INK, true);
        nodeState.setLayoutParams(lpM(-2, -2, 0, 4, 0, 10));
        c.addView(nodeState);
        // Barra de sincronização (100%)
        LinearLayout bar = row();
        bar.setBackground(round(Color.parseColor("#E6F2E9"), 0, 99));
        View fill = new View(this);
        fill.setBackground(grad(GREEN2, Color.parseColor("#57C785"), 99));
        bar.addView(fill, new LinearLayout.LayoutParams(0, dp(10), 1f));
        c.addView(bar, lp(-1, dp(10)));
        TextView desc = tv("Sua chave e a validação ficam no seu aparelho. O nó só entrega os "
            + "blocos da rede — ele não vê seu saldo nem consegue gastar seu dinheiro.",
            14, MUTED, false);
        desc.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        c.addView(desc);
        b.addView(c);

        LinearLayout rows = col();
        rows.setLayoutParams(lpM(-1, -2, 0, 10, 0, 0));
        rows.addView(infoRow("Altura do bloco", "3.828.935"));
        LinearLayout inUse = row();
        pad(inUse, 2, 13, 2, 13);
        inUse.addView(tv("Nó em uso", 14, GREEN_TXT, false),
            new LinearLayout.LayoutParams(0, -2, 1f));
        nodeInUse = tv("Oficial (padrão)", 14, INK, true);
        nodeInUse.setGravity(Gravity.END);
        inUse.addView(nodeInUse);
        rows.addView(inUse);
        rows.addView(infoRow("Espaço usado no aparelho", "~1,8 GB (exemplo)"));
        rows.addView(infoRow("Sincroniza", "Wi-Fi + carregando"));
        b.addView(rows);

        b.addView(h2("Qual nó usar?"));
        String[][] opts = {
            {"Nó oficial  ·  PADRÃO",
             "Remoto e mantido pelo projeto: o caminho mais confiável e leve, sem baixar a "
             + "blockchain. Se ele cair, o app troca sozinho para um nó de reserva."},
            {"Servidor local / próprio",
             "Seu computador ou servidor em casa rodando o Monero, pela rede local, VPN ou Tor. "
             + "Soberania total, sem ocupar o celular."},
            {"Nó local no aparelho",
             "Opcional e avançado: a blockchain podada ocupa hoje ~105 GiB — só para aparelhos "
             + "com muito espaço livre."}};
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            LinearLayout o = row();
            o.setGravity(Gravity.TOP);
            pad(o, 16, 16, 16, 16);
            TextView radio = tv("◉", 18, GREEN, false);
            radio.setTag("radio");
            o.addView(radio, lpM(dp(28), -2, 0, 0, 4, 0));
            LinearLayout texts = col();
            texts.addView(tv(opts[i][0], 15, INK, true));
            TextView d = tv(opts[i][1], 13, MUTED, false);
            d.setLayoutParams(lpM(-1, -2, 0, 3, 0, 0));
            texts.addView(d);
            o.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
            o.setOnClickListener(v -> pickNode(idx));
            o.setLayoutParams(lpM(-1, -2, 0, 5, 0, 5));
            nodeOpts.add(o);
            b.addView(o);
        }

        TextView backupBtn = ghostBtn("☁ Backup na conta Google (opcional)", Color.parseColor("#0B5C33"));
        backupBtn.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        backupBtn.setOnClickListener(v -> go(11));
        b.addView(backupBtn);

        TextView note = tv("Trocar de nó não muda seu saldo nem seu histórico: eles vivem na "
            + "sua chave, no seu celular. Detalhes no documento de arquitetura.", 13, MUTED, false);
        note.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        b.addView(note);

        pickNode(0);
        return screen(b);
    }

    void pickNode(int idx) {
        nodeSel = idx;
        String[][] names = {
            {"Nó oficial conectado ●", "Oficial (padrão)"},
            {"Servidor local conectado ●", "Servidor local / próprio"},
            {"Nó local sincronizado ●", "Local no aparelho"}};
        if (nodeState != null) nodeState.setText(names[idx][0]);
        if (nodeInUse != null) nodeInUse.setText(names[idx][1]);
        if (homePill != null)
            homePill.setText("● " + names[idx][0].replace(" ●", "") + " · bloco 3.828.935");
        for (int i = 0; i < nodeOpts.size(); i++) {
            LinearLayout o = nodeOpts.get(i);
            boolean sel = i == idx;
            o.setBackground(round(sel ? Color.parseColor("#F2FAF4") : Color.WHITE,
                sel ? GREEN2 : BORDER, 18));
            TextView radio = (TextView) o.getChildAt(0);
            radio.setText(sel ? "◉" : "○");
            radio.setTextColor(sel ? GREEN : Color.parseColor("#B9D8C3"));
        }
    }

    // ---------- ENVIAR ----------
    View buildSend() {
        LinearLayout b = col();
        b.addView(h2("Enviar XMR"));
        b.addView(tv("Cole um endereço ou leia um QR Code. A assinatura acontece só no seu aparelho.",
            14, MUTED, false));
        EditText amount = new EditText(this);
        amount.setText("0,10");
        amount.setTextSize(22);
        amount.setTypeface(Typeface.DEFAULT_BOLD);
        amount.setTextColor(INK);
        amount.setGravity(Gravity.CENTER);
        amount.setBackground(round(Color.WHITE, Color.parseColor("#D8E8DC"), 16));
        pad(amount, 16, 16, 16, 16);
        amount.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        b.addView(amount);
        TextView conv = tv("≈ R$ 193,78 (exemplo) · taxa estimada 0,000032 XMR", 13, MUTED, false);
        conv.setGravity(Gravity.CENTER);
        conv.setLayoutParams(lpM(-1, -2, 0, 10, 0, 0));
        b.addView(conv);
        TextView btn = primaryBtn("Revisar e confirmar com biometria");
        btn.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
        btn.setOnClickListener(v -> go(2));
        b.addView(btn);
        TextView back = ghostBtn("Voltar", Color.parseColor("#0B5C33"));
        back.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        back.setOnClickListener(v -> go(0));
        b.addView(back);
        return screen(b);
    }

    // ---------- RECEBER ----------
    View buildRecv() {
        LinearLayout b = col();
        TextView t = h2("Receber XMR");
        t.setGravity(Gravity.CENTER);
        b.addView(t);
        TextView sub = tv("Mostre o QR ou compartilhe o endereço.\nUm endereço novo é gerado a "
            + "cada recebimento, por privacidade.", 14, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        b.addView(sub);

        QrView qr = new QrView(this);
        LinearLayout qrWrap = col();
        qrWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        qrWrap.addView(qr, lp(dp(214), dp(214)));
        qrWrap.setLayoutParams(lpM(-1, -2, 0, 24, 0, 0));
        b.addView(qrWrap);
        TextView qrNote = tv("(QR decorativo do protótipo — não escaneável)", 12, FAINT, false);
        qrNote.setGravity(Gravity.CENTER);
        qrNote.setLayoutParams(lpM(-1, -2, 0, 8, 0, 0));
        b.addView(qrNote);

        final String addr = "87aBcDeFgHiJkLmNoPqRsTuVwXyZ1234567890ExemploFicticio"
            + "NaoUseParaReceberNada000000000000000";
        TextView addrView = tv(addr, 12, Color.parseColor("#2D5A40"), false);
        addrView.setTypeface(Typeface.MONOSPACE);
        addrView.setBackground(round(SOFT, Color.parseColor("#A9D8BA"), 16));
        pad(addrView, 15, 15, 15, 15);
        addrView.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        b.addView(addrView);

        TextView copy = ghostBtn("Copiar endereço", Color.parseColor("#0B5C33"));
        copy.setLayoutParams(lpM(-1, -2, 0, 16, 0, 0));
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("endereço XMR (exemplo)", addr));
            Toast.makeText(this, "Endereço fictício copiado (simulação).", Toast.LENGTH_SHORT).show();
        });
        b.addView(copy);
        TextView back = ghostBtn("Voltar", Color.parseColor("#0B5C33"));
        back.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        back.setOnClickListener(v -> go(0));
        b.addView(back);
        return screen(b);
    }


    // ---------- ONBOARDING (simulação) ----------
    EditText input(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextSize(16);
        e.setTextColor(INK);
        e.setHintTextColor(FAINT);
        e.setBackground(round(Color.WHITE, Color.parseColor("#D8E8DC"), 16));
        pad(e, 16, 15, 16, 15);
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    View buildWelcome() {
        LinearLayout b = col();
        TextView logo = tv("Umbra XMR", 34, INK, true);
        logo.setGravity(Gravity.CENTER);
        logo.setLayoutParams(lpM(-1, -2, 0, 42, 0, 4));
        b.addView(logo);
        TextView sub = tv("Banco Monero sem custódia\nSua chave, seu dinheiro.", 16, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        b.addView(sub);

        TextView create = primaryBtn("Criar carteira nova");
        create.setLayoutParams(lpM(-1, -2, 0, 38, 0, 0));
        create.setOnClickListener(v -> go(8));
        b.addView(create);

        TextView restore = ghostBtn("Restaurar com frase de 25 palavras", Color.parseColor("#0B5C33"));
        restore.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        restore.setOnClickListener(v -> go(10));
        b.addView(restore);

        TextView restoreGoogle = ghostBtn("Restaurar com conta Google", Color.parseColor("#0B5C33"));
        restoreGoogle.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        restoreGoogle.setOnClickListener(v -> go(12));
        b.addView(restoreGoogle);

        TextView demo = ghostBtn("Continuar sem conta (demo)", MUTED);
        demo.setLayoutParams(lpM(-1, -2, 0, 14, 0, 0));
        demo.setOnClickListener(v -> go(0));
        b.addView(demo);

        TextView note = tv("Simulação: ainda não há carteira real nem fundos. "
            + "A frase mostrada na criação é só um exemplo — nunca use uma frase de exemplo "
            + "para guardar dinheiro de verdade.", 13, MUTED, false);
        note.setGravity(Gravity.CENTER);
        note.setLayoutParams(lpM(-1, -2, 8, 28, 8, 0));
        b.addView(note);
        return screen(b);
    }

    View buildCreateSeed() {
        LinearLayout b = col();
        b.addView(h2("Sua frase de recuperação"));
        TextView warn = tv("⚠ EXEMPLO — NÃO USE esta frase. Na carteira de verdade, "
            + "anote as 25 palavras em papel, fora do celular, e nunca compartilhe: "
            + "quem tem a frase tem os fundos.", 14, RED, true);
        warn.setBackground(round(Color.parseColor("#FDF1F0"), Color.parseColor("#F0D2CF"), 16));
        pad(warn, 16, 14, 16, 14);
        warn.setLayoutParams(lpM(-1, -2, 0, 8, 0, 0));
        b.addView(warn);

        LinearLayout grid = col();
        grid.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        for (int r = 0; r < 5; r++) {
            LinearLayout rowL = row();
            for (int c = 0; c < 5; c++) {
                int i = r * 5 + c;
                TextView w = tv((i + 1) + ". " + seedExample[i], 13, INK, true);
                w.setGravity(Gravity.CENTER);
                w.setBackground(round(SOFT, BORDER, 12));
                pad(w, 2, 11, 2, 11);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
                if (c > 0) p.setMargins(dp(7), 0, 0, 0);
                rowL.addView(w, p);
            }
            if (r > 0) rowL.setLayoutParams(lpM(-1, -2, 0, 7, 0, 0));
            grid.addView(rowL);
        }
        b.addView(grid);

        TextView next = primaryBtn("Anotei — confirmar frase");
        next.setLayoutParams(lpM(-1, -2, 0, 24, 0, 0));
        next.setOnClickListener(v -> go(9));
        b.addView(next);
        TextView back = ghostBtn("Voltar", MUTED);
        back.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        back.setOnClickListener(v -> go(7));
        b.addView(back);
        return screen(b);
    }

    View buildConfirmSeed() {
        LinearLayout b = col();
        b.addView(h2("Confirme sua frase"));
        b.addView(tv("Digite as palavras pedidas para provar que anotou. "
            + "(Nesta simulação, confira na tela anterior.)", 14, MUTED, false));
        confirm1 = input("Palavra nº 3", false);
        confirm1.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        b.addView(confirm1);
        confirm2 = input("Palavra nº 11", false);
        confirm2.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        b.addView(confirm2);
        confirm3 = input("Palavra nº 19", false);
        confirm3.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        b.addView(confirm3);

        TextView ok = primaryBtn("Confirmar e criar carteira (simulação)");
        ok.setLayoutParams(lpM(-1, -2, 0, 24, 0, 0));
        ok.setOnClickListener(v -> {
            boolean good = confirm1.getText().toString().trim().equalsIgnoreCase(seedExample[2])
                && confirm2.getText().toString().trim().equalsIgnoreCase(seedExample[10])
                && confirm3.getText().toString().trim().equalsIgnoreCase(seedExample[18]);
            if (!good) {
                alert("Confira as palavras",
                    "Alguma palavra não bate com a frase de exemplo. Volte e confira a anotação.");
                return;
            }
            alert("Carteira criada (simulação)",
                "Na versão de verdade, sua chave ficaria só neste aparelho, protegida por "
                + "biometria/PIN. Quer ativar também o backup criptografado na conta Google?");
            go(11);
        });
        b.addView(ok);
        TextView skip = ghostBtn("Entrar direto no app (demo)", MUTED);
        skip.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        skip.setOnClickListener(v -> go(0));
        b.addView(skip);
        TextView back = ghostBtn("Ver a frase de novo", Color.parseColor("#0B5C33"));
        back.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        back.setOnClickListener(v -> go(8));
        b.addView(back);
        return screen(b);
    }

    View buildRestore() {
        LinearLayout b = col();
        b.addView(h2("Restaurar carteira"));
        b.addView(tv("Digite suas 25 palavras, separadas por espaço, na ordem. "
            + "A restauração acontece no aparelho — a frase nunca é enviada a servidor nenhum. "
            + "(Simulação: qualquer texto com 25 palavras é aceito.)", 14, MUTED, false));
        restoreInput = input("palavra1 palavra2 palavra3 …", false);
        restoreInput.setMinLines(4);
        restoreInput.setGravity(Gravity.TOP);
        restoreInput.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
        b.addView(restoreInput);
        TextView count = tv("0 de 25 palavras", 13, FAINT, false);
        count.setLayoutParams(lpM(-1, -2, 2, 8, 0, 0));
        b.addView(count);
        restoreInput.addTextChangedListener(new TextWatcher() {
            public void afterTextChanged(Editable e) {
                count.setText(wordCount(e.toString()) + " de 25 palavras");
            }
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
        });

        TextView ok = primaryBtn("Restaurar carteira (simulação)");
        ok.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
        ok.setOnClickListener(v -> {
            int n = wordCount(restoreInput.getText().toString());
            if (n != 25) {
                alert("Frase incompleta",
                    "A frase do Monero tem 25 palavras — você digitou " + n + ". Confira e tente de novo.");
                return;
            }
            Toast.makeText(this, "Carteira restaurada (simulação).", Toast.LENGTH_LONG).show();
            go(0);
        });
        b.addView(ok);
        TextView back = ghostBtn("Voltar", MUTED);
        back.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        back.setOnClickListener(v -> go(7));
        b.addView(back);
        return screen(b);
    }

    View buildRestoreGoogle() {
        LinearLayout b = col();
        b.addView(h2("Restaurar com conta Google"));
        restoreGoogleBody = col();
        b.addView(restoreGoogleBody);
        renderRestoreGoogle();
        return screen(b);
    }

    void renderRestoreGoogle() {
        if (restoreGoogleBody == null) return;
        restoreGoogleBody.removeAllViews();
        LinearLayout b = restoreGoogleBody;

        b.addView(tv("Se você ativou o backup criptografado, ele fica guardado no seu "
            + "Google Drive embaralhado com a senha do cofre. O Google nunca vê sua chave: "
            + "para restaurar, você entra na conta e digita a senha do cofre aqui no aparelho. "
            + "Sem a senha, o backup não abre — nesse caso, use a frase de 25 palavras.", 14, MUTED, false));

        if (!restoreGoogleConnected) {
            TextView login = primaryBtn("Entrar com Google (simulação)");
            login.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
            login.setOnClickListener(v -> {
                restoreGoogleConnected = true;
                renderRestoreGoogle();
            });
            b.addView(login);
            TextView note = tv("Nesta fase o login é simulado: nenhum dado sai do aparelho "
                + "e nenhuma conta real é acessada.", 13, FAINT, false);
            note.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
            b.addView(note);
        } else {
            LinearLayout acc = card();
            acc.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
            acc.addView(tv("Conta conectada (simulação)", 13, FAINT, false));
            acc.addView(tv("naofumi.exemplo@gmail.com", 17, INK, true));
            acc.addView(tv("☁ Backup criptografado encontrado no Drive · 21/12/2026 às 18:42 (exemplo)",
                14, GREEN, true));
            b.addView(acc);

            EditText pw = input("Senha do cofre", true);
            pw.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
            b.addView(pw);

            TextView ok = primaryBtn("Restaurar backup (simulação)");
            ok.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
            ok.setOnClickListener(v -> {
                if (pw.getText().toString().trim().isEmpty()) {
                    alert("Senha do cofre necessária",
                        "Digite a senha do cofre para abrir o backup criptografado. "
                        + "Ela nunca foi enviada ao Google — só você sabe.");
                    return;
                }
                googleConnected = true;
                backupOn = true;
                backupWhen = "21/12/2026 às 18:42 (exemplo)";
                renderBackup();
                Toast.makeText(this, "Carteira restaurada do backup (simulação).",
                    Toast.LENGTH_LONG).show();
                go(0);
            });
            b.addView(ok);

            TextView other = ghostBtn("Usar outra conta", MUTED);
            other.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
            other.setOnClickListener(v -> {
                restoreGoogleConnected = false;
                renderRestoreGoogle();
            });
            b.addView(other);
        }

        TextView back = ghostBtn("Voltar", MUTED);
        back.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
        back.setOnClickListener(v -> go(7));
        b.addView(back);
    }

    int wordCount(String s) {
        String t = s.trim();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    // ---------- BACKUP GOOGLE (simulação) ----------
    View buildBackup() {
        LinearLayout b = col();
        b.addView(h2("Backup na conta Google"));
        backupBody = col();
        b.addView(backupBody);
        renderBackup();
        return screen(b);
    }

    void renderBackup() {
        if (backupBody == null) return;
        backupBody.removeAllViews();
        LinearLayout b = backupBody;

        TextView expl = tv("Opcional e desligado por padrão. O login Google serve só para "
            + "guardar um backup criptografado no seu Drive — não é a conta do banco. "
            + "A criptografia acontece no seu celular, com uma senha que só você sabe: "
            + "o Google nunca vê sua chave, e sem a senha o arquivo é inútil. "
            + "A frase de 25 palavras continua sendo o backup principal.", 14, MUTED, false);
        b.addView(expl);

        if (!googleConnected) {
            TextView login = primaryBtn("Entrar com Google (simulação)");
            login.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
            login.setOnClickListener(v -> {
                googleConnected = true;
                renderBackup();
                Toast.makeText(this, "Conectado (simulação — sem OAuth real nesta fase).",
                    Toast.LENGTH_LONG).show();
            });
            b.addView(login);
            TextView note = tv("Nesta fase o login é simulado: nenhum dado sai do aparelho "
                + "e nenhuma conta real é acessada.", 13, FAINT, false);
            note.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
            b.addView(note);
        } else {
            LinearLayout acc = card();
            acc.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
            acc.addView(tv("Conta conectada (simulação)", 13, FAINT, false));
            acc.addView(tv("naofumi.exemplo@gmail.com", 17, INK, true));
            acc.addView(tv(backupOn
                ? "☁ Backup criptografado salvo no Drive · " + backupWhen
                : "Backup criptografado: desligado", 14,
                backupOn ? GREEN : MUTED, backupOn));
            b.addView(acc);

            if (!backupOn) {
                b.addView(h2("Ativar backup criptografado"));
                b.addView(tv("Crie a senha do cofre. Ela criptografa o backup no aparelho "
                    + "e nunca é enviada a ninguém — se esquecer, só a frase de 25 palavras "
                    + "recupera a carteira.", 14, MUTED, false));
                EditText pw = input("Senha do cofre", true);
                pw.setLayoutParams(lpM(-1, -2, 0, 16, 0, 0));
                b.addView(pw);
                TextView strength = tv("Força da senha: —", 13, FAINT, true);
                strength.setLayoutParams(lpM(-1, -2, 2, 8, 0, 0));
                b.addView(strength);
                pw.addTextChangedListener(new TextWatcher() {
                    public void afterTextChanged(Editable e) {
                        String s = e.toString();
                        int score = 0;
                        if (s.length() >= 8) score++;
                        if (s.length() >= 12) score++;
                        if (s.matches(".*[0-9].*")) score++;
                        if (s.matches(".*[^A-Za-z0-9].*")) score++;
                        if (s.matches(".*[A-Z].*") && s.matches(".*[a-z].*")) score++;
                        String[] labels = {"muito fraca", "fraca", "razoável", "boa", "forte", "muito forte"};
                        strength.setText("Força da senha: " + (s.isEmpty() ? "—" : labels[score]));
                        strength.setTextColor(score >= 4 ? GREEN : score >= 2 ? AMBER : RED);
                    }
                    public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
                    public void onTextChanged(CharSequence s, int a, int b2, int c) {}
                });
                EditText pw2 = input("Repita a senha do cofre", true);
                pw2.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
                b.addView(pw2);

                TextView act = primaryBtn("Ativar backup criptografado (simulação)");
                act.setLayoutParams(lpM(-1, -2, 0, 22, 0, 0));
                act.setOnClickListener(v -> {
                    String s = pw.getText().toString();
                    if (s.length() < 8) {
                        alert("Senha curta", "Use pelo menos 8 caracteres — de preferência uma frase longa só sua.");
                        return;
                    }
                    if (!s.equals(pw2.getText().toString())) {
                        alert("Senhas diferentes", "A confirmação não bate com a senha do cofre.");
                        return;
                    }
                    backupOn = true;
                    backupWhen = new SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale.forLanguageTag("pt-BR"))
                        .format(new Date()) + " (exemplo)";
                    renderBackup();
                    Toast.makeText(this, "Backup criptografado salvo (simulação).", Toast.LENGTH_LONG).show();
                });
                b.addView(act);
            } else {
                TextView upd = ghostBtn("Atualizar backup agora (simulação)", Color.parseColor("#0B5C33"));
                upd.setLayoutParams(lpM(-1, -2, 0, 18, 0, 0));
                upd.setOnClickListener(v -> {
                    backupWhen = new SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale.forLanguageTag("pt-BR"))
                        .format(new Date()) + " (exemplo)";
                    renderBackup();
                });
                b.addView(upd);
                TextView del = ghostBtn("Apagar backup do Drive", RED);
                del.setBackground(round(Color.WHITE, Color.parseColor("#F0D2CF"), 18));
                del.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
                del.setOnClickListener(v -> {
                    backupOn = false;
                    backupWhen = "";
                    renderBackup();
                    Toast.makeText(this, "Backup apagado (simulação). A frase continua valendo.",
                        Toast.LENGTH_LONG).show();
                });
                b.addView(del);
            }

            TextView disc = ghostBtn("Desconectar conta Google", MUTED);
            disc.setLayoutParams(lpM(-1, -2, 0, 12, 0, 0));
            disc.setOnClickListener(v -> {
                googleConnected = false;
                renderBackup();
            });
            b.addView(disc);
        }

        TextView enter = ghostBtn("Ir para o app", Color.parseColor("#0B5C33"));
        enter.setLayoutParams(lpM(-1, -2, 0, 20, 0, 0));
        enter.setOnClickListener(v -> go(0));
        b.addView(enter);
    }

    void alert(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg)
            .setPositiveButton("OK", null).show();
    }

    /** QR decorativo/fictício, igual ao do protótipo HTML. */
    static class QrView extends View {
        QrView(Context c) { super(c); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();
            Paint p = new Paint();
            p.setColor(Color.WHITE);
            canvas.drawRect(0, 0, w, h, p);
            int n = 25;
            float padPx = w * 0.07f;
            float s = (w - padPx * 2) / n;
            Random rnd = new Random(42);
            p.setColor(INK);
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++)
                    if (rnd.nextDouble() > 0.52)
                        canvas.drawRect(padPx + i * s, padPx + j * s,
                            padPx + (i + 1) * s, padPx + (j + 1) * s, p);
            int[][] finders = {{0, 0}, {n - 7, 0}, {0, n - 7}};
            for (int[] f : finders) {
                p.setColor(INK);
                canvas.drawRect(padPx + f[0] * s, padPx + f[1] * s,
                    padPx + (f[0] + 7) * s, padPx + (f[1] + 7) * s, p);
                p.setColor(Color.WHITE);
                canvas.drawRect(padPx + (f[0] + 1) * s, padPx + (f[1] + 1) * s,
                    padPx + (f[0] + 6) * s, padPx + (f[1] + 6) * s, p);
                p.setColor(INK);
                canvas.drawRect(padPx + (f[0] + 2) * s, padPx + (f[1] + 2) * s,
                    padPx + (f[0] + 5) * s, padPx + (f[1] + 5) * s, p);
            }
        }
    }
}
