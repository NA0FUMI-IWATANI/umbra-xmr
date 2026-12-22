# Umbra XMR

Banco Monero (XMR) sem custódia para celular, com pagamento por aproximação (NFC), cartão/tag registrada e backup criptografado opcional na conta Google.

> **Estado atual:** protótipo Android navegável (dados fictícios, sem fundos reais) + arquitetura completa. A versão com carteira real está em desenvolvimento.

## O que é

- **Sem custódia:** a chave fica só no aparelho; frase de recuperação de 25 palavras.
- **Nó oficial por padrão**, com opção de nó local no aparelho ou servidor próprio.
- **Pagamento por aproximação** celular↔celular, sempre com confirmação.
- **Aba Cartão:** tag/cartão registrado para receber e pagar (a chave nunca vai na tag), com limite por aproximação e bloqueio/revogação.
- **Backup opcional** criptografado no Google Drive (login Google só para o backup; o Google nunca vê a chave).
- Tema clean verde com branco; saldo em XMR e em moeda fiduciária (BRL, USD, EUR...).

## Estrutura

- `app/` — código-fonte do app Android (Java, sem dependências; `build.sh` compila com JDK + Android SDK).
- `docs/arquitetura.md` — arquitetura técnica, decisões, segurança e roteiro de fases.
- `docs/prototipo.html` — protótipo navegável das telas.

## Aviso

Software em desenvolvimento, sem auditoria de segurança. Não use para guardar valores que você não pode perder. Carteira do dia a dia = pouco saldo.

## Licença

MIT — veja [LICENSE](LICENSE).
