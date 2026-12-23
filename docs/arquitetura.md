# Umbra XMR (nome provisório) — arquitetura técnica

> App estilo banco para Monero (XMR) no celular: **sem custódia** (a chave fica só no aparelho),
> **nó oficial remoto por padrão** (mais confiável e leve), com **nó local no aparelho ou em
> servidor próprio como opções**, **pagamento por aproximação (NFC)** e **cartão/tag NFC
> registrada para receber e para pagar**.
> Documento de arquitetura — nenhum fundo real envolvido nesta fase.
> Atualizado em 22/12/2026. Valores e tamanhos citados são dessa data e mudam com o tempo.

---

## 1. A ideia em uma frase

Uma carteira Monero com cara de banco digital (saldo, extrato, pagar por aproximação, QR),
mas sem banco no meio: o usuário é o dono das chaves, a carteira no celular valida as
transações localmente e nenhum servidor guarda saldo, histórico ou fundos de ninguém.
Por padrão o app se conecta ao **nó oficial do projeto** (remoto); quem quiser pode trocar
para um nó local no aparelho ou um servidor próprio em casa.

## 2. O achado que muda o desenho: o tamanho da blockchain

Este é o ponto mais importante do documento, e ele ajusta a ideia original do "mini nó":

- A blockchain do Monero **completa** ocupa hoje **~265 GiB**; a versão **podada (pruned)**,
  **~105 GiB** (documentação oficial do Monero, números de 05/10/2026) — e cresce todo dia,
  um bloco a cada ~2 minutos.
- Ou seja: **um nó podado de verdade não cabe na maioria dos celulares** (um aparelho de
  128 GB ficaria sem espaço para todo o resto; mesmo um de 256 GB sofreria), e a sincronização
  inicial baixaria mais de 100 GB — inviável em dados móveis e pesado até no Wi-Fi.

### Como resolver sem abandonar a ideia — decisão do Naofumi (22/12/2026)

**O nó local é opcional.** Por padrão, o app usa o **nó oficial remoto do projeto**, por ser
o caminho mais confiável: sincronização rápida, sem baixar dezenas de GB, sem gastar bateria
nem armazenamento, e com disponibilidade cuidada por quem mantém o serviço. Quem quiser mais
soberania troca nas configurações:

| Modo | Como funciona | Espaço no celular | Para quem |
|---|---|---|---|
| **Nó oficial (padrão)** | A biblioteca oficial da carteira (`wallet2`) roda embutida no app e valida tudo localmente; o nó oficial remoto (mantido pelo projeto) é só a fonte de blocos/transações | ~1–3 GB (cache da carteira) | Todo mundo — caminho recomendado |
| **Servidor local / próprio** | Igual, mas a fonte de dados é um `monerod` (podado ou completo) num PC, Raspberry ou servidor do usuário em casa, acessado pela rede local, VPN ou Tor; o app pede endereço/porta (e login, se houver) | ~0 | Quem já tem ou quer montar o próprio nó |
| **Nó local no aparelho (opcional)** | `monerod --prune-blockchain` embutido de verdade no celular | ~105 GiB+ | Só aparelhos com 512 GB+ e usuário consciente do custo |

Uma precisão de linguagem: a rede Monero em si não tem um "nó oficial central" — ela é uma
rede de pares. "Nó oficial" aqui é o **nó remoto padrão mantido pelo projeto Umbra XMR**,
pré-configurado no app (com nós de reserva para não depender de um único servidor).

#### O que o nó oficial vê — e o que ele não vê

Continua **sem custódia**, porque a confiança não está no nó:

- **Não vê** a seed nem as chaves (de visualização ou de gasto): elas nunca saem do aparelho.
- **Não vê** saldo nem histórico: quem varre os blocos e monta o extrato é a carteira local,
  com a chave de visualização guardada no celular.
- **Não consegue gastar nem congelar** fundos: assinar transação só acontece no aparelho,
  com biometria/PIN. Se o nó oficial cair ou o projeto acabar, o usuário troca de nó nas
  configurações e continua com o mesmo dinheiro — nada fica preso no servidor.
- **Não consegue mentir** sobre transações de forma útil: a validação criptográfica é local
  (`wallet2`); um nó malicioso no máximo atrasa ou omite dados, o que o app detecta ao
  comparar altura de bloco com outras fontes e pode contornar trocando de nó.
- **Vê**, sim: o endereço IP do aparelho, os horários de conexão e os blocos pedidos — e,
  ao transmitir uma transação, sabe que ela saiu daquele IP (não sabe de quem é nem o valor,
  que vão protegidos pelo protocolo). Isso é privacidade de rede menor que a do nó próprio,
  mitigável com Tor/VPN e com a opção de servidor local.

É o desenho que Cake Wallet e Monero.com já usam (carteira local + nó remoto padrão +
opção de nó próprio), justamente por equilibrar confiabilidade e autocustódia.

## 3. Componentes

```
┌─────────────────────────────────────────────────────────────┐
│  App Android (Kotlin + Jetpack Compose)                     │
│  telas estilo banco · biometria · QR · extrato local        │
├──────────────┬──────────────────┬───────────────────────────┤
│  Carteira    │  Conexão ao nó   │  NFC                      │
│  wallet2     │  oficial (padrão)│  HCE (pagar) +            │
│  (C++ via    │  local/servidor  │  reader (cobrar)          │
│   JNI)       │  local           │                           │
├──────────────┴──────────────────┴───────────────────────────┤
│  Cofre: Android Keystore (StrongBox quando houver)          │
│  seed cifrada · chave só sai com biometria/PIN              │
└─────────────────────────────────────────────────────────────┘
        │  blocos/tx (Tor opcional)        ▲ cobrança NFC
        ▼                                  │ (outro celular)
  Nó oficial remoto (padrão) ou nó local/  └── pagador/recebedor
  servidor próprio (opções) → rede Monero
```

1. **App Android** — Kotlin + Compose, visual clean verde e branco, estilo banco (ver protótipo).
   Android primeiro: é onde o NFC de pagamento é viável sem pedir permissão à Apple
   (no iPhone, HCE é restrito e exige entitlement especial, hoje basicamente na Europa).
2. **Carteira `wallet2`** — a biblioteca C++ oficial do Monero compilada para Android (NDK)
   e acessada via JNI. É o mesmo código da carteira de referência: gera a seed de 25 palavras,
   deriva chaves de visualização/gasto, varre blocos, monta e assina transações.
   Alternativas a avaliar na fase 2: `monero-java` (bindings JNI/RPC sobre o core oficial,
   mantida e atualizada para o Monero v0.18.5.4) e o código aberto de carteiras existentes
   (Cake Wallet/Monerujo) como referência de integração Android.
3. **Conexão ao nó (oficial por padrão)** — camada de sincronização sobre o `wallet2`:
   por padrão conecta no nó oficial remoto do projeto (com nós de reserva e troca automática
   em caso de falha), baixa blocos novos, valida localmente e mantém cache enxuto.
   Nas configurações, o usuário pode apontar para um **servidor local/próprio** (endereço,
   porta, login opcional; rede local, VPN ou Tor) ou ativar o **nó local no aparelho**
   (podado, módulo opcional, com aviso claro dos ~105 GiB). Sincroniza em segundo plano
   só no Wi-Fi/carregando (configurável), com pausa automática em bateria baixa.
4. **NFC** — dois papéis:
   - **Pagar:** HCE (Host Card Emulation): o app emula um "cartão" com um AID próprio
     (registrado, fora das bandeiras Visa/Master — não é pagamento EMV, é protocolo nosso
     entre dois aparelhos com o app ou com uma maquininha nossa).
   - **Cobrar:** modo reader: o celular de quem cobra lê o de quem paga e envia a cobrança
     (valor + endereço de recebimento descartável + descrição).
   - **Cartão/tag registrada:** o app também lê e grava tags NFC físicas (adesivo, chaveiro
     ou cartão) vinculadas à carteira — para **receber** (tag com endereço de cobrança) e
     para **pagar** por aproximação. Detalhes e segurança na §4A: a chave nunca vai na tag.
   - Importante: **não** funciona em maquininha de cartão comum. Aproximação aqui é
     celular ↔ celular (ou celular ↔ terminal próprio). Pagar em loja com maquininha
     exigiria parceria com bandeira/adquirente e custódia — fora do desenho sem custódia.
5. **Cofre** — seed e chaves cifradas com chave do Android Keystore, liberadas por
   biometria/PIN; StrongBox (chip seguro) quando o aparelho tiver. Nada de chave em texto
   puro, nada em nuvem, nada de backup automático da seed.

## 4. Fluxo de pagamento por aproximação (passo a passo)

1. Quem cobra digita o valor (XMR ou R$, convertido na hora) e toca em "Cobrar".
   O app gera um **endereço descartável** (subendereço) só para essa cobrança.
2. Os celulares se encostam. Por NFC, o cobrador envia: valor, endereço descartável,
   descrição e um código único da cobrança (anti-repetição).
3. O pagador vê a cobrança na tela — valor em XMR e R$, quem está cobrando — e confirma
   com **biometria**. Sem confirmação, nada sai. (Proteção contra cobrança surpresa.)
4. O app do pagador monta e **assina a transação no aparelho** (`wallet2`), valida
   localmente na carteira e transmite à rede Monero pelo nó configurado (oficial por padrão). Se estiver sem internet, a transação assinada
   pode voltar por NFC para o cobrador transmitir — pagamento funciona até offline de um lado.
5. Os dois aparelhos mostram **"validado localmente ✓"** em segundos.
6. A rede confirma no próximo bloco (**~2 min** em média). O valor recebido **libera para
   gastar depois de 10 blocos (~20 min)** — regra do protocolo Monero, não do app.

## 4A. Cartão/tag NFC registrada — receber e pagar (decisão do Naofumi, 22/12/2026)

Além do celular ↔ celular, o usuário pode **registrar uma tag NFC física** (adesivo,
chaveiro ou cartão) no app e usá-la nos **dois sentidos**: receber e pagar. A regra de
ouro, que vale para tudo abaixo: **a chave de gasto nunca é gravada na tag**. Tag comum
(NTAG e afins) é memória legível e **copiável** por qualquer pessoa com um celular perto —
quem copiar a tag não pode conseguir gastar nada com a cópia.

### Registro/vínculo no app

1. Em "Meu cartão", o usuário toca em "Registrar tag" e encosta a tag/cartão no celular.
2. O app lê o identificador da tag, gera um **código de vínculo** aleatório e grava na tag
   apenas dados públicos: endereço de cobrança (subendereço dedicado à tag) + código de
   vínculo. Nada secreto.
3. O vínculo fica guardado **só no aparelho** (código ↔ limites ↔ permissões da tag).
   Uma mesma carteira pode ter várias tags (ex.: adesivo da loja para receber, cartão
   pessoal para pagar), cada uma com nome, limite e permissões próprios.

### Uso 1 — Receber com a tag

- A tag guarda o **endereço de cobrança** (subendereço dedicado, para não expor o endereço
  principal). Quem vai pagar encosta o celular na tag: o app do pagador abre já com o
  endereço preenchido e a pessoa só digita/confirma o valor com biometria, como no §4.
- Ideal para loja, feira, balcão, entregador: a tag fica fixa no local, sem precisar
  mostrar o celular nem o QR.
- Risco conhecido: alguém pode **colar outra tag por cima** com endereço de outra pessoa
  (golpe do QR trocado, versão NFC). Mitigações: o app do pagador mostra um nome/identidade
  associada quando a cobrança é assinada, e o recebedor confere o recebimento no próprio
  app. Para valores altos, confirmar o endereço por outro canal continua valendo.

### Uso 2 — Pagar com o cartão/tag (desenho em camadas)

Pagar é o sentido perigoso, porque envolve **autorizar gasto**. Por isso, em camadas:

- **Camada 1 — tag simples (identificação + confirmação no celular).** A tag só diz
  "sou o cartão do usuário X" (código de vínculo). Encostar o cartão no celular/terminal de
  quem cobra dispara uma **notificação no celular do dono** com valor e cobrador; o
  pagamento só sai depois de **biometria/PIN no aparelho do dono**, onde a transação é
  assinada como sempre. Copiaram a tag? Sem o celular e a biometria do dono, a cópia não
  paga nada. Exige o celular do dono por perto e online — é o preço da segurança sem chip.
- **Limite por aproximação:** cada cartão tem um teto configurável por transação (e,
  opcionalmente, por dia). Cobrança acima do teto é recusada ou exige abrir o app e
  confirmar manualmente. Limite baixo = prejuízo máximo baixo em qualquer cenário.
- **Camada 2 — cartão com chip seguro (evolução).** Um cartão com secure element (como
  cartão de banco/JavaCard) guarda uma chave **dentro do chip**, que assina sem nunca
  expô-la e não pode ser copiada. Aí o cartão paga sozinho, sem o celular do dono — mas
  exige fabricar/comprar cartões, provisionar a chave no chip e tratar o cartão como
  dinheiro vivo: perdeu, quem achou pode gastar até o limite. Entra só depois de demanda
  real e auditoria; o desenho sem custódia se mantém (a chave é do usuário, no chip dele).

### Perda, roubo e revogação

- Em "Meu cartão", **Bloquear/revogar** invalida o código de vínculo na hora: a tag física
  vira um pedaço de plástico inútil para pagar, e o endereço de cobrança dela deixa de ser
  usado (fundos já recebidos nele continuam do usuário — revogar não apaga dinheiro).
- Como a chave nunca esteve na tag, **perder a tag não perde fundos** (camada 1). Na
  camada 2 (chip seguro), perder o cartão é como perder dinheiro até o limite — por isso
  limite baixo e revogação rápida são obrigatórios nesse desenho.
- O app avisa ao detectar uso de tag revogada/desconhecida tentando cobrar do usuário.

### Em que fase entra

- **Receber com tag:** simples (ler/gravar NDEF com endereço) — entra junto da Fase 4
  (NFC de verdade), ou até antes como recurso de leitura.
- **Pagar camada 1:** depende do protocolo de cobrança assinada da Fase 4 + notificação/
  confirmação no celular do dono — entra na Fase 4 ou logo depois (4B).
- **Pagar camada 2 (chip seguro):** fora do roteiro inicial; decisão futura, com hardware,
  custo por cartão e auditoria próprios.


## 4B. Entrada na carteira (decisão do Naofumi, 22/12/2026)

### Criação e restauração pela frase

- **Boas-vindas:** três caminhos — criar carteira nova, restaurar com frase, ou
  continuar sem conta (demo). Nenhum deles exige login: a carteira é sem custódia e
  funciona sem identidade.
- **Criar:** a seed de 25 palavras é gerada no aparelho (entropia do sistema), mostrada
  uma vez com aviso para anotar fora do celular (papel), e o app pede a confirmação de
  algumas palavras antes de concluir. Tela da frase protegida contra print/gravação.
- **Restaurar:** digitar as 25 palavras (validação de contagem e checksum da lista de
  palavras do Monero); a restauração e a varredura acontecem no aparelho — a frase nunca
  é enviada a servidor nenhum. Altura de restauração opcional para acelerar a varredura.
- No protótipo atual esse fluxo é **simulação rotulada**: frase de exemplo claramente
  fictícia ("exemplo — não use"), sem carteira real. A geração de verdade entra na Fase 2
  (carteira testnet).

- **Sem login nem backup em nuvem** (decisão do Naofumi, 22/12/2026, antes da
  primeira publicação: o backup via Google foi removido do projeto). A recuperação
  é só pela frase de 25 palavras anotada em papel.

## 5. Tempos reais (sem prometer "instantâneo" errado)

| Etapa | Tempo típico | O que significa |
|---|---|---|
| Encostar → cobrança na tela | < 1 s | NFC local |
| Biometria → transação assinada e validada localmente | segundos | O pagador não pode mais "desfazer" |
| Transação vista pelo recebedor (0 confirmações) | segundos–1 min | Válida e na rede, ainda fora de bloco |
| 1ª confirmação (entrou num bloco) | ~2 min (média; varia) | Praticamente irreversível para valores do dia a dia |
| Valor liberado para gastar (10 blocos) | ~20 min (média) | Regra de consenso do Monero |

**Sobre aceitar com 0 confirmações:** para um café, faz sentido — a transação já foi validada
localmente e está na rede; reverter exigiria gasto duplo bem-sucedido, difícil e caro no
Monero. Para valor alto, o app deve sugerir esperar 1–10 confirmações. O app mostra os dois
estados com clareza ("validado no seu aparelho" ≠ "confirmado na rede"), como no protótipo.

## 6. Segurança

- **Seed de 25 palavras** gerada no aparelho, mostrada uma vez no cadastro com confirmação
  de que o usuário anotou (offline, papel). Sem seed, sem recuperação — o app precisa
  deixar isso brutalmente claro, com teste de backup.
- **Chaves** cifradas via Keystore + biometria/PIN; limite de tentativas; bloqueio do app
  ao sair; tela de seed protegida contra print/gravação.
- **Endereços descartáveis** por cobrança/recebimento (subendereços) para não expor
  o endereço principal nem ligar pagamentos entre si.
- **Cobrança NFC assinada e com código único** (nonce + validade curta): impede repetir
  uma cobrança antiga ou adulterar o valor no caminho.
- **Nó oficial sem custódia:** o servidor padrão só entrega blocos e retransmite transações
  já assinadas; não guarda chaves, saldo nem histórico, e não há o que vazar, congelar ou
  falir com o dinheiro do usuário. Se ele cair, o app troca para nó de reserva ou para o nó
  configurado pelo usuário. Serviços opcionais (cotação XMR/R$) são só leitura e podem ser
  desligados.
- **Sem backup em nuvem:** nenhum login, nenhum arquivo fora do aparelho. A frase de
  25 palavras em papel é o único backup (§4B).
- **Cartão/tag sem chave:** tag comum é copiável, então ela nunca guarda seed nem chave;
  só identifica e dispara confirmação com biometria no celular do dono, com limite por
  aproximação e revogação imediata (§4A).
- **Código aberto e builds reproduzíveis** como meta: num app sem custódia, o usuário
  precisa poder verificar que o app faz o que promete. Auditoria antes de mainnet.

## 7. Limitações honestas

1. **Espaço/sincronização:** nó podado completo (~105 GiB hoje) não é viável como padrão
   no celular — daí o nó oficial remoto como padrão e o local como opção (§2). Mesmo assim,
   a carteira precisa sincronizar na primeira vez/restauração: pode levar minutos a horas
   dependendo da idade da carteira (mitigado com altura de restauração e view tags).
2. **Dependência e privacidade do nó oficial:** o padrão é mais confiável, mas o servidor
   vê IP/horários e é um ponto de falha operacional (mitigado com nós de reserva, troca
   automática e as opções de servidor local/próprio ou nó no aparelho). Manter o nó oficial
   tem custo de servidor e exige monitoramento — é infraestrutura do projeto, não do usuário.
4. **Bateria e dados:** varrer blocos custa CPU e rede. Padrão: sincronizar no Wi-Fi e
   carregando; em dados móveis, só o essencial. Precisa de medição real em aparelho.
3. **Aproximação não é maquininha:** só funciona entre aparelhos com o app (ou terminal
   próprio). Não paga em loja comum, não é Pix, não é cartão.
5. **Liquidez/cotação:** XMR oscila; o saldo em R$ é estimativa. Comprar/vender XMR
   dentro do app transformaria o projeto em intermediário regulado — fora do escopo.
6. **iPhone:** NFC de pagamento (HCE) é restrito na Apple; uma versão iOS nasceria sem
   aproximação ou dependendo de entitlement. Android primeiro.
7. **Lojas de app:** a Google Play tem política específica para apps cripto; carteiras
   **sem custódia** estão fora do escopo da exigência de licença (esclarecimento do Google
   de 2025, formalizado em 2026 com autodeclaração de carteira não custodial na
   Financial Features Declaration). Mesmo assim, há revisão e risco de exigências novas.
   Distribuição alternativa: APK direto/F-Droid.
8. **Regulação no Brasil:** a Lei 14.478/2022 e as Resoluções BCB 519/520/521 (em vigor
   desde fev/2026) regulam quem presta serviço com cripto **para terceiros** (custódia,
   intermediação, troca). Um app de autocustódia, em que o desenvolvedor nunca toca nas
   chaves nem nos fundos, não é prestadora de serviços de ativos virtuais — a autocustódia
   continua lícita. **Mas:** se um dia o app oferecer compra/venda, custódia ou pagamento
   em reais, entra no perímetro do Banco Central e precisa de autorização. Isto é leitura
   geral, não parecer jurídico: antes de lançar publicamente, vale uma consulta com
   advogado da área. Obrigações fiscais do usuário (declaração etc.) continuam existindo
   e o app pode ajudar com relatórios locais.
9. **Responsabilidade do usuário:** perdeu a seed e o celular, perdeu o dinheiro.
   Não existe "esqueci minha senha" sem custódia. O cadastro precisa educar isso.

## 8. Roteiro de construção em fases

| Fase | Entrega | Critério de pronto |
|---|---|---|
| **0. Protótipo** ✅ | Visual navegável + esta arquitetura | Naofumi aprova visual e rumo |
| **1. App Android (visual real)** | Telas em Kotlin/Compose, dados fictícios, NFC simulado | Instala no POCO F5 e navega igual ao protótipo |
| **2. Carteira testnet** | `wallet2` via JNI, seed de verdade (criação/restauração por frase), saldo/enviar/receber em rede de teste (stagenet/testnet), nó oficial remoto como padrão; recuperação só pela frase de 25 palavras | Enviar e receber XMR de teste entre dois aparelhos |
| **3. Nó configurável** | Seletor Oficial / Servidor local / Nó no aparelho, nós de reserva com troca automática, Tor opcional, medições de bateria/dados; nó oficial de produção monitorado | Trocar de nó sem perder saldo/histórico; sync inicial e diário medidos em aparelho real |
| **4. NFC de verdade + cartão/tag** | HCE + reader, protocolo de cobrança assinada, confirmação biométrica; registrar tag, receber com a tag e pagar camada 1 (identificação + biometria no celular do dono, limite e revogação) | Pagar encostando dois celulares e com a tag registrada, na testnet |
| **5. Endurecimento** | Auditoria de segurança, código aberto, builds reproduzíveis, testes com usuários | Revisão externa sem achados críticos |
| **6. Mainnet** | Lançamento gradual, limites de valor sugeridos no início, suporte e educação de seed | Usuários reais com valores pequenos sem incidentes |

Fora do roteiro (decisões futuras): iOS, cartão com chip seguro que paga sozinho (camada 2 da §4A), terminal de cobrança para lojas, compra/venda (exigiria regulação).
Nó podado no aparelho saiu desta lista: aprovado para a próxima versão como
modo nó local/servidor local experimental (§13, decisão de 23/12/2026).

## 9. Decisões já tomadas

- Sem custódia: chave só no aparelho. ✔ (decisão do Naofumi)
- Estilo banco: saldo, extrato, ações rápidas. ✔
- Pagamento por aproximação celular ↔ celular. ✔
- Cartão/tag NFC registrada nos dois usos: receber (endereço de cobrança na tag) e pagar
  (identificação + confirmação no celular do dono; chip seguro como evolução). ✔ (decisão do Naofumi, 22/12/2026)
- Nó oficial remoto como padrão (mais confiável); nó local no aparelho e servidor
  local/próprio como opções nas configurações. ✔ (decisão do Naofumi, 22/12/2026)
- Sem login nem backup em nuvem (backup via Google removido antes da primeira
  publicação); frase de 25 palavras é o único backup. ✔ (decisão do Naofumi, 22/12/2026)
- Modo nó local/servidor local experimental aprovado para a próxima versão:
  nó podado no aparelho (TV box 24h, cartão SD/armazenamento externo),
  servindo RPC padrão na rede local para o Umbra e outros apps Monero,
  com usuário/senha opcionais e avisos. ✔ (decisão do Naofumi, 23/12/2026; ver §13)
- Nome **Umbra XMR** é provisório, só para o protótipo ter identidade. Trocar é fácil.

## 10. Fontes

- Tamanho da blockchain (completa ~265 GiB, podada ~105 GiB, 05/10/2026):
  documentação oficial do Monero — https://docs.getmonero.org/running-node/monerod-systemd/
- `wallet2` embutido no app, nó remoto como fonte de dados (desenho Cake Wallet/Monero.com):
  http://moneroacademy.com/learn/building-monero-integrations/building-a-light-wallet
- Biblioteca `monero-java` (JNI/RPC sobre o core oficial): https://github.com/woodser/monero-java/
- NFC HCE no Android: https://developer.android.google.cn/develop/connectivity/nfc/hce?hl=en
- Bloco ~2 min, liberação após 10 blocos (~20 min):
  https://moneroacademy.com/learn/how-monero-works/block-confirmations-and-locks
- Google Play e carteiras sem custódia:
  https://support.google.com/googleplay/android-developer/answer/16329703
- Brasil — Lei 14.478/2022, Resoluções BCB 519/520/521 e autocustódia:
  https://coinfoco.com/pt-br/brasil/marco-legal-criptoativos-lei-14478/

## 11. Próxima decisão do Naofumi

1. **Nome:** fica "Umbra XMR" por enquanto ou quer outro rumo de nome?
2. **Próximo passo:** partir para a Fase 1 (app Android instalável com esse visual,
   já com o seletor de nó) ou ajustar o protótipo antes?

---

## 12. Estado real da implementação (22/12/2026 — versão "pronta para uso real")

A pedido do Naofumi, as fases 2–4 foram construídas de uma vez em
`app-real/` (APK `UmbraXMR-real.apk`, pacote `app.umbra.xmr.real`, instala ao
lado do protótipo). Ele foi avisado dos riscos e disse que não guardará todo
o saldo nesta carteira; os avisos de uso seguro estão dentro do app.

### O que é real

- **Carteira**: Monero Wallet SDK for Android 1.0.0 (equipe Molly, GPL-3.0,
  Maven Central), `wallet2` oficial em processo sandbox isolado. Criar
  (chave gerada no aparelho com SecureRandom + redução mod l, frase de 25
  palavras derivada dela), restaurar por frase (checksum validado), saldo,
  extrato, enviar (prévia com taxa → confirmação biometria/PIN → assina e
  transmite), receber com subendereços e QR. Mainnet/testnet/stagenet.
  Arquivo da carteira cifrado com AES-256-GCM (chave no Android Keystore);
  frase guardada cifrada só para backup/exportação do dono; tela da frase
  com FLAG_SECURE; trava por PIN/biometria.
- **Nó**: padrão = nós públicos (Cake Wallet, SethForPrivacy, MoneroDevs na
  mainnet; MoneroDevs na testnet) com sonda de disponibilidade na abertura
  (em 22/12/2026, Cake e testnet responderam; os outros dois não) e opção de
  servidor local/próprio configurável. Nó local no aparelho não é oferecido
  (~105 GB). Limitação do SDK 1.0.0: nó com login RPC (auth) não suportado.
- **NFC**: cobrar via HCE (AID proprietário `F0554D425241584D52`, cobrança
  `umbra://pay?addr&amount&nonce`, validade 5 min) e pagar lendo cobrança
  por APDU ou tag NDEF; revisão + confirmação sempre antes de assinar.
- **Cartão/tag**: registrar tag real (UID + gravar endereço de cobrança em
  NDEF), receber pela tag, pagar com identificação da tag + confirmação no
  celular, limite por aproximação, bloquear/revogar/remover. Chave nunca na tag.
- **Moeda fiduciária**: seletor BRL/USD/EUR/GBP/ARS/JPY na tela inicial e na
  aba Nó; cotação XMR via **CoinGecko** (`/simple/price?ids=monero`),
  cache local com data/hora e aviso quando offline/antiga. Saldo exato é
  sempre o XMR; fiduciário é estimativa.
- **Sem login nem backup em nuvem**: recuperação só pela frase de 25 palavras
  (backup via Google removido em 22/12/2026, antes da primeira publicação).

### O que foi testado e o que não foi

- Testado aqui: compilação completa e verificação do APK (aapt2/apksigner,
  libs nativas arm64/armeabi-v7a/x86_64), redução do escalar, nós públicos
  respondendo RPC e API de cotação ao vivo.
- **Não testado**: aparelho real (sem emulador/dispositivo neste ambiente) —
  abertura/sincronização da carteira, envio/recebimento, NFC/HCE entre dois
  celulares e gravação em tag física dependem do teste no POCO F5.
- **Sem auditoria de segurança** e assinatura debug: uso pessoal com valor
  pequeno; distribuir exige chave de produção, código aberto (GPL-3.0) e
  auditoria. Primeiro uso recomendado: testnet/stagenet, depois mainnet com
  valor bem pequeno, conferindo recebimento e envio.

---

## 13. Próxima versão — modo nó local / servidor local experimental (decisão do Naofumi, 23/12/2026)

Funcionalidade **aprovada para a próxima versão** (registrada aqui; ainda não
implementada). Hoje o nó local no aparelho não é oferecido porque a
blockchain podada tem ~105 GiB (§2). A ideia do Naofumi: deixar o nó
funcional para quem quiser deixar o aparelho ligado 24h — pensado para
**TV box** na tomada, com **cartão de memória ou armazenamento externo**
(HD/SSD USB) — transformando o aparelho num **servidor Monero da casa**.

### O que o modo deve fazer

- Rodar um nó Monero **podado** (`--prune-blockchain`, ~105 GiB hoje e
  crescendo) no próprio aparelho, como serviço em segundo plano que
  sobrevive a reinícios e retoma a sincronização de onde parou.
- **Escolha do armazenamento** da blockchain: memória interna, cartão de
  memória (SD) ou armazenamento externo/USB, com verificação de espaço
  livre antes de começar (recomendar ≥128 GB livres) e aviso se o volume
  for removido/desconectado.
- Servir como **servidor Monero padrão (RPC)** na rede local — ex.:
  `192.168.0.10:18081` — para o próprio Umbra (no mesmo aparelho ou no
  celular) **e para outros programas/apps** de carteira Monero (Cake
  Wallet, Monerujo, GUI/CLI no computador etc.), que só precisam apontar
  para esse endereço em vez de um nó público.
- **Usuário/senha opcionais** para o RPC (autenticação do daemon), com a
  tela do app mostrando endereço, porta e estado (sincronizando %, altura
  do bloco, pares conectados) para facilitar configurar os outros apps.
  Observação: a limitação atual do SDK (§12) é do lado cliente — carteira
  conectando em nó com login RPC; resolver/confirmar isso faz parte desta
  entrega se o Umbra for conectar no próprio servidor com senha.
- Começar **experimental e desligado por padrão**, atrás de aviso claro;
  o padrão continua sendo nó remoto/público, e servidor próprio externo
  continua como opção.

### Avisos que a tela de ativação precisa mostrar

- **Espaço:** ~105 GiB hoje (podado) e crescendo; sem espaço, não ativa.
- **Sincronização inicial longa:** horas a dias dependendo de internet,
  processador e velocidade do armazenamento; o servidor só fica utilizável
  depois de sincronizar.
- **Desgaste de cartão SD:** sincronizar e manter o nó escreve muito;
  cartão lento deixa tudo devagar e pode desgastar/falhar com o tempo —
  HD/SSD externo é o recomendado; cartão é o quebra-galho.
- **Aparelho ligado 24h na tomada** (TV box é o caso ideal; em celular,
  bateria e aquecimento tornam o modo pouco prático).
- **Acesso externo só via VPN/Tor:** expor o RPC direto para a internet é
  inseguro; fora de casa, conectar via VPN para a rede local ou Tor, nunca
  abrindo a porta no roteador sem proteção.
- Quem usa o servidor (outros apps/pessoas da casa) revela ao nó IP e
  horários de uso, como em qualquer nó remoto — a diferença é que o nó é
  da própria pessoa.

### Critério de pronto (quando for implementado)

TV box (ou aparelho Android equivalente) com armazenamento externo
sincroniza o nó podado, o Umbra no celular conecta nele pela rede local e
envia/recebe, e pelo menos um outro app/programa Monero conecta no mesmo
endereço RPC e funciona. Issue de acompanhamento no GitHub do projeto.
