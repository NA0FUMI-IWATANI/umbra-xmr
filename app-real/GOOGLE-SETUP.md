# Ativar login Google + backup criptografado no Drive

O código já está pronto no app. Cada usuário entra com a **conta Google
do próprio aparelho** e o backup vai para o Drive dele — não é uma conta
específica do dono do projeto. O que falta é o **registro OAuth do app**
(uma única vez, feito pelo desenvolvedor no Google Cloud dele) e colar o
client ID no código; esse registro não dá acesso à conta de nenhum usuário. Sem isso, o botão do app explica o que falta
— nenhum login é simulado.

## Passo a passo (uma vez)

1. Acesse https://console.cloud.google.com e crie um projeto (ex.: "Umbra XMR").
2. **APIs e serviços → Biblioteca**: ative a **Google Drive API**.
3. **APIs e serviços → Tela de consentimento OAuth**:
   - Tipo: Externo.
   - Nome do app: Umbra XMR; e-mail de suporte: o seu.
   - Escopo: adicione `.../auth/drive.appdata` (pasta privada do app no Drive
     do usuário — o app não enxerga o resto do Drive).
   - Enquanto estiver em modo de teste, adicione seu e-mail como usuário de teste.
4. **APIs e serviços → Credenciais → Criar credenciais → ID do cliente OAuth**:
   - Tipo **Android**:
     - Nome do pacote: `app.umbra.xmr.real`
     - SHA-1 do certificado de assinatura desta build:
       `73:FD:72:6F:93:FF:AD:40:D4:3B:49:CE:C2:FC:78:1A:C3:DC:A2:00`
       (chave debug atual do projeto; se trocar a chave de assinatura,
       cadastre o novo SHA-1 aqui também)
   - Tipo **Aplicativo da Web** (sem origens/redirects): copie o **Client ID**
     gerado (termina em `.apps.googleusercontent.com`).
5. Cole o client ID Web em
   `app/src/main/kotlin/app/umbra/xmr/real/GoogleBackup.kt`,
   na constante `GoogleConfig.WEB_CLIENT_ID`, e recompile (`./build.sh`).
6. No app: aba **Nó → Entrar com Google** → salvar backup com senha do cofre.
   Para restaurar em outro aparelho: tela inicial → **Restaurar com conta
   Google** → senha do cofre.

## Como o backup funciona (e o que o Google vê)

- O arquivo sobe **já criptografado no aparelho**: PBKDF2-HMAC-SHA512
  (600 mil iterações, sal aleatório) + AES-256-GCM, com a **senha do cofre**
  que só você sabe (diferente da senha do Google).
- Fica na pasta privada do app (`appDataFolder`): invisível no Drive comum e
  inacessível a outros apps.
- O Google vê só metadados (existência/tamanho/data do arquivo). Não vê
  chave, frase, saldo nem histórico, e não consegue gastar nem congelar nada.
- A **frase de 25 palavras em papel continua sendo o backup principal**:
  esqueceu a senha do cofre e perdeu o aparelho, só a frase recupera.
- Dá para desconectar e apagar o backup no app a qualquer momento.

## Antes de distribuir para outras pessoas

- Publicar a tela de consentimento OAuth (sair do modo de teste) pode exigir
  verificação do Google por causa do escopo do Drive.
- Usar uma chave de assinatura de produção própria (não a debug) e cadastrar
  o SHA-1 dela no passo 4.
- Política de privacidade pública (o Google pede na verificação).
