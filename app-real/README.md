# Umbra XMR — versão real

App Android estilo banco para Monero (XMR), **sem custódia**: a chave fica só
no aparelho. Tema clean verde/branco aprovado no protótipo.

## O que é real nesta versão

- **Carteira Monero de verdade** sobre o
  [Monero Wallet SDK for Android](https://github.com/mollyim/monero-wallet-sdk)
  (equipe Molly, GPL-3.0), que embute o `wallet2` oficial em processo sandbox
  isolado. Criar/restaurar com frase de 25 palavras real, saldo e extrato
  reais, enviar/receber reais (mainnet, testnet ou stagenet).
- **Nó remoto configurável**: padrão = nós públicos conhecidos com sonda de
  disponibilidade; opção de servidor local/próprio. O nó só entrega blocos —
  não vê chave/saldo/histórico e não pode gastar nem congelar nada.
  Nó local no aparelho não é oferecido (blockchain podada ≈ 105 GB).
- **NFC celular↔celular**: cobrar via HCE (AID proprietário) e pagar lendo a
  cobrança (APDU ou tag NDEF), sempre com revisão + confirmação
  (biometria/PIN) antes de assinar. Sem confirmação, nada sai.
- **Cartão/tag registrada**: registrar tag (UID + gravar endereço de cobrança
  em NDEF), receber pela tag, pagar com identificação da tag + confirmação no
  celular, limite por aproximação, bloquear/revogar. **A chave nunca vai na tag.**
- **Saldo em moeda fiduciária** (BRL/USD/EUR/GBP/ARS/JPY) com cotação XMR da
  CoinGecko, cache local e aviso quando offline; o saldo exato é sempre o XMR.
- **Trava do app** por PIN e/ou biometria; arquivo da carteira cifrado com
  AES-256-GCM (chave no Android Keystore); tela da frase com FLAG_SECURE.
- **Backup Google (opcional)**: código completo de login + backup
  criptografado no Drive (`appDataFolder`, PBKDF2-HMAC-SHA512 600k +
  AES-256-GCM com senha do cofre). **Falta só o registro OAuth do app**
  (uma vez, pelo desenvolvedor) — passo a passo em `GOOGLE-SETUP.md`.
  Cada usuário entra com a conta Google do próprio aparelho. Sem credenciais,
  o app explica o que falta; nenhum login é simulado.

## Avisos de uso seguro (também dentro do app)

- **Sem auditoria de segurança.** Teste primeiro em testnet/stagenet ou com
  valor bem pequeno na mainnet. Não guarde todo o seu saldo aqui.
- A **frase de 25 palavras em papel** é o backup principal. Quem tem a frase
  tem o dinheiro; sem ela não há recuperação.
- Assinatura atual é chave **debug** (teste direto no aparelho). Distribuir
  para outras pessoas exige chave de produção, código aberto (GPL-3.0 do SDK)
  e auditoria.

## Build

```bash
./build.sh   # baixa dependências via curl p/ local-maven e compila offline
```

Saída do APK debug em `app/build/outputs/apk/debug/`
(pacote `app.umbra.xmr.real`, instala ao lado do protótipo).

> Nota do repositório público: binários, dependências baixadas
> (`local-maven/`), `build/` e keystores não são versionados. A assinatura
> debug local usa uma keystore fora do repo; quem clonar deve gerar a
> própria (e cadastrar o SHA-1 dela no Google Cloud, se for usar o login).

Estrutura: `app/src/main/kotlin/app/umbra/xmr/real/`
(`MainActivity`, `WalletManager`, `Vault`, `NfcCharge`, `UmbraHceService`,
`GoogleBackup`).
