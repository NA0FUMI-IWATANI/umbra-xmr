# Umbra XMR

Banco Monero (XMR) sem custódia para celular, com pagamento por aproximação
(NFC) e cartão/tag registrada. Sem login nem backup em nuvem: a recuperação
é só pela frase de 25 palavras.

> **Estado atual:** versão real compilada (`app-real/`, pacote
> `app.umbra.xmr.real`) com carteira Monero de verdade, NFC, cartão/tag e
> saldo em moeda fiduciária. Ainda **sem auditoria de segurança** e sem
> teste completo em aparelho real: teste primeiro em testnet/stagenet ou
> com valor bem pequeno.

## Prévia

![Prévia do Umbra XMR: telas do app com a aba Cartão, tema verde e branco](docs/previa.svg)

*Exemplo das telas do app (início, aba Cartão e conexão com a rede), no
tema clean verde com branco. Imagem em `docs/previa.svg` (PNG incorporado).*

## O que é

- **Sem custódia:** a chave fica só no aparelho; frase de recuperação de
  25 palavras real.
- **Carteira real** sobre o
  [Monero Wallet SDK for Android](https://github.com/mollyim/monero-wallet-sdk)
  (equipe Molly), que embute o `wallet2` oficial do Monero.
- **Nó remoto por padrão** (nós públicos conhecidos, com sonda de
  disponibilidade), com opção de servidor local/próprio. Nó local no
  aparelho ainda não é oferecido (blockchain podada ≈ 105 GB) — está
  planejado para a próxima versão (ver abaixo).
- **Pagamento por aproximação** celular↔celular (NFC/HCE), sempre com
  revisão + confirmação (biometria/PIN) antes de assinar.
- **Aba Cartão:** tag/cartão registrado para receber e pagar (a chave nunca
  vai na tag), com limite por aproximação e bloqueio/revogação.
- **Sem login nem backup em nuvem:** a frase de 25 palavras anotada em
  papel é o único backup e a única forma de recuperação.
- Tema clean verde com branco; saldo em XMR e em moeda fiduciária
  (BRL, USD, EUR, GBP, ARS, JPY) com cotação da CoinGecko.

## Próxima versão (planejado)

**Modo nó local / servidor local experimental:** rodar um nó Monero
podado (~105 GiB) no próprio aparelho — pensado para TV box ligada 24h,
com cartão de memória ou armazenamento externo — servindo como servidor
Monero padrão (RPC, ex. porta 18081 na rede local) para o próprio Umbra
e para outros programas/apps de carteira Monero, com usuário/senha
opcionais. Avisos previstos na ativação: espaço necessário,
sincronização inicial longa, desgaste de cartão SD (HD/SSD externo
recomendado) e acesso externo só via VPN/Tor. Detalhes em
`docs/arquitetura.md` (§13). Ainda não implementado.

## Estrutura

- `app-real/` — código-fonte da **versão real** (Kotlin/Gradle).
  Comece por `app-real/README.md`.
- `app/` — protótipo Android navegável original (Java, dados fictícios).
- `docs/arquitetura.md` — arquitetura técnica, decisões, segurança e
  roteiro de fases.
- `docs/prototipo.html` — protótipo navegável das telas.
- `docs/previa.svg` — imagem de exemplo das telas (prévia acima).

## Aviso

Software em desenvolvimento, sem auditoria de segurança. Não use para
guardar valores que você não pode perder; não guarde todo o seu saldo aqui.
A frase de 25 palavras em papel é o único backup.

## Licença

**GPL-3.0** — veja [LICENSE](LICENSE).

O repositório começou sob MIT quando continha só o protótipo e a
arquitetura. A versão real incorpora o Monero Wallet SDK, que é GPL-3.0;
por isso o projeto como um todo é distribuído sob a GPL-3.0, e o arquivo
`LICENSE` foi substituído explicitamente (antes MIT, agora o texto
completo da GPL-3.0). Créditos e fontes do SDK:
<https://github.com/mollyim/monero-wallet-sdk>.
