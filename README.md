# 🦊 Arquivos da Raposa

App pessoal do Lucas, feito do zero, pra Ahri ajudar a organizar os arquivos
do celular — com lista antes de qualquer mudança, o sim dele, digital pra
apagar e quarentena. Visual **A · Noite das Caudas** (azul-noite, caudas
brancas, máscara oficial, cartões de vidro).

Este README explica os conceitos de cada fatia, porque a ideia é aprender
junto, não só usar.

## v0.15 — quarentena de pasta inteira (esta)

A RetroArch não saiu na v0.14: dentro dela moravam 10 arquivos
ocultos de nand do Azahar. A ponte nem lista oculto, então não dava
pra quarentenar arquivo a arquivo — e pasta com arquivo dentro não
é pasta vazia. O Lucas pediu apagar tudo do RetroArch; faltava a
ferramenta certa.

Nova ação de proposta revisada, **"quarentena-pasta"**
(`{"acao":"quarentena-pasta","de":"RetroArch"}`; no cliente da Ahri,
`ponte.py quarentena-pasta "RetroArch"`):

- **A pasta inteira vai como um item só**, com subpastas e ocultos
  junto, pra mesma quarentena de sempre. Os metadados guardam a
  origem e a marca de pasta (5º campo no `quarentena.tsv`; linha
  antiga de arquivo continua lendo igual).
- **Revisar mostra o tamanho do sim**: "Pasta inteira: RetroArch
  (N arquivos, X KB) → Quarentena", com caixinha, contando os
  ocultos. Proposta não é ordem, como sempre.
- **Proteções iguais às da pasta-vazia**: nunca pasta do sistema
  (Android, DCIM, Download e cia.), nunca oculta nem a própria
  quarentena, dentro do escopo, revalida na execução, e o lote
  direto `/mover` recusa — pasta inteira também revisa. Item dentro
  de uma pasta que a mesma proposta já leva é recusado na chegada.
- **Escopo acompanha**: pasta de topo quarentenada sai do escopo
  salvo; restaurar ou desfazer devolve a pasta ao lugar (sem
  sobrescrever — colisão ganha sufixo) e o topo volta ao escopo.
- **Apagar de vez continua digital**: na aba Quarentena, apagar uma
  pasta guardada apaga a árvore inteira — só depois da digital do
  Lucas, nunca pela ponte.

Por baixo: `Organizador.moverPasta` faz rename quando dá (mesmo
armazenamento, instantâneo, leva tudo junto); se falhar, copia a
árvore conferindo o tamanho de cada arquivo e só então apaga a
origem. Link simbólico é recriado como link, sem seguir o alvo.

## v0.14 — apagar a casca inteira

Pedido do Lucas: apagar as pastas **RetroArch** e **citra-emu**
inteiras. As duas viraram casca — citra-emu vazia na raiz, RetroArch
só com subpastas vazias de emulador. Mas a regra da v0.9 recusava
pasta de topo do escopo, então a casca nunca saía.

O que mudou, sem afrouxar a regra de verdade:

- **Topo não-sistema pode sair** por proposta revisada, igual a
  qualquer pasta vazia: Revisar mostra "Pasta vazia: RetroArch →
  Remover", com caixinha, e o lote direto continua recusando.
- **Pasta do sistema nunca**: Android, DCIM, Pictures, Movies,
  Music, Download, Documents, Alarms, Notifications, Ringtones,
  Recordings e Books são protegidas — o Android recria a maioria
  mesmo, e nenhuma proposta remove uma delas. Oculta e quarentena
  continuam fora, como sempre.
- **Escopo acompanha**: removendo uma pasta de topo, ela sai do
  escopo autorizado salvo na hora (não faz sentido autorizar pasta
  que não existe). Desfazer recria a estrutura **e** devolve a pasta
  ao escopo.
- **Oculto tem nome no erro**: a checagem de "vazia" enxerga arquivo
  oculto que a ponte nem lista. Se algo bloqueia, o erro diz quantos
  e quais são (caminho relativo, só o nome, nunca o conteúdo) — aí
  Lucas e Ahri decidem com informação, não no escuro.
- **Marcador de resíduo sai junto**: `.nomedia`, `.gitkeep` e
  `.keep` são marcadores vazios que emulador/app deixa pra trás;
  eles não bloqueiam e são removidos com a pasta. O desfazer recria
  as pastas, não os marcadores. Qualquer outro oculto — arquivo ou
  pasta — bloqueia nomeado, sem descer dentro dele.

O farejador local "Pastas vazias" do Revisar também passou a listar
a casca de topo não-sistema como um item só.

## v0.13 — o instalador que chamava a si mesmo

Bug real, filmado pelo Lucas: ele tocou num `.apk` dentro da Download,
no próprio app, tocou **Instalar** — e o app respondeu "Pra instalar,
salve o .apk na Download e toque nele aqui dentro", a recusa feita pra
cópia vinda de outro app. O diálogo de instalar até apareceu duas
vezes no vídeo, e aí mora a causa: desde a v0.10 o Arquivos da Raposa
aparece no "abrir com" de `.apk` e virou o padrão. Ao tocar Instalar,
o intent de instalação — sem destino nomeado — voltava pra ele mesmo,
que copiava o arquivo pro cache interno (o caminho de "veio de fora")
e aí recusava a própria cópia. Um loop educado, mas loop.

A correção, em `Instalador.java` (lógica pura, testável na JVM):

- **Nunca nós mesmos**: antes de chamar, o app pergunta ao Android
  quem sabe instalar e escolhe o instalador do sistema, excluindo o
  próprio pacote. Se não houver nenhum, mensagem calma e específica.
- **Caminho canonicalizado dos dois lados**: `/sdcard`,
  `/storage/emulated/0` e `/storage/self/primary` são o mesmo lugar;
  comparar texto cru erra. A checagem de "dentro do armazenamento"
  agora resolve symlink e `..` antes de comparar, com fronteira de
  pasta (pasta irmã com prefixo igual não passa).
- **Trava no loop**: se um intent com a nossa própria autoridade de
  provider chegar de volta, ele resolve pro arquivo real e oferece
  instalar, sem cópia no cache.

A proteção continua igual: provider só serve dentro do armazenamento
externo, só leitura, permissão temporária só pro instalador escolhido,
e quem confirma a instalação é o sistema e o Lucas.

Teste no celular: tocar num `.apk` na Download aqui dentro → Instalar
→ tem que abrir o instalador do sistema, uma vez só.

## v0.12 — ícone novo, escolhido pelo Lucas

O ícone antigo era idêntico ao de outro app nosso. O Lucas escolheu
entre três opções a **raposinha branca espiando por cima da pasta
âmbar**, caudas em volta, fundo azul-noite estrelado — arquivos e
raposa num desenho só.

Como o ícone entra no Android:

- `res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` —
  a arte nos tamanhos clássicos (48 a 192 px), a 86% sobre o
  azul-noite da própria arte, com margem pra recorte.
- `res/mipmap-anydpi-v26/ic_launcher{,_round}.xml` — o **ícone
  adaptativo**: fundo azul-noite (`#001D4C`, amostrado da arte) +
  frente com a raposinha a 72% no centro
  (`res/drawable-nodpi/ic_launcher_foreground.png`), longe das
  bordas que o recorte redondo/quadrado do launcher pode cortar.
- Os cantos brancos da imagem gerada foram preenchidos com o
  azul-noite, pra não aparecer moldura branca no recorte.

Nada além do ícone mudou: mesmo package, mesma chave, mesmas
permissões — instala por cima preservando tudo.

## v0.11 — aviso de atualização pelo GitHub

O código mora agora num repositório público:
<https://github.com/lucasluankm/arquivos-da-raposa>. Chave de
assinatura, senhas e código de pareamento **não** vão pro GitHub —
ficam só no aparelho e na máquina de build (ver `.gitignore`).

Ao abrir, no máximo 1x por dia, o app consulta a release mais
recente do repositório. **Se estiver tudo atualizado, nada
aparece** — sem pop-up, sem cartão, sem mensagem. Se houver
versão nova, aparece um cartão discreto no Início e nos Ajustes
com **Baixar** (baixa o .apk pra Download/APKs e oferece instalar
pelo instalador do sistema) e **Depois** (esconde até a próxima
checagem diária). Nada baixa ou instala sozinho: só com toque.
Nos Ajustes, o botão **Verificar atualização** checa na hora e
responde discretamente se já estiver na mais recente.

### Como compilar

Sem Gradle: `bash build.sh` roda aapt2 → javac → d8 → zipalign →
apksigner (JDK 17 + Android SDK em `~/workspace/tools`). É preciso
uma chave própria: gere um keystore e um `keystore.properties`
local (fora do Git) com os dados dela. Sem a chave original, o
APK compilado não instala por cima do oficial — é assim que o
Android garante que atualização vem da mesma fonte.

## v0.10 — visualizador principal ("abrir com")

O Lucas quer ler tudo aqui: chega um PDF no WhatsApp, ele toca, e o
Arquivos da Raposa é quem abre — sem app de propaganda no caminho.

### O conceito: intent e o padrão do Android

Quando um app quer mostrar um arquivo que ele não sabe abrir, ele
lança um **intent** `ACTION_VIEW` dizendo "tenho um arquivo deste
tipo (MIME), quem sabe abrir?". O Android junta os apps que se
declararam capazes no manifesto (**intent filter**) e mostra a
folhinha **"abrir com"**. Se o Lucas marcar **"sempre"**, o Android
guarda esse padrão — quem decide e guarda é o **Android**, não a
gente; o nosso trabalho é só aparecer na lista e abrir direito.
Desfazer: Configurações do Android > Aplicativos > Arquivos da
Raposa > Abrir por padrão > Limpar padrões. É uma vez **por tipo**
de arquivo (PDF, imagem, texto...).

O filtro novo cobre PDF, texto, Markdown, HTML, imagem, áudio,
vídeo, Word (.docx), CSV, zip e APK, nos esquemas `content://` e
`file://`. O arquivo que vem de fora é **copiado pro cache interno**
(nome de exibição via `OpenableColumns`, nome limpo e com extensão
garantida) e aberto no mesmo visualizador calmo da v0.8; **Voltar**
fecha e retorna pro app de origem. Intent estranho vira tela calma
com a máscara, nunca crash.

### HTML local, trancado

`.htm`/`.html` (o relatório AIDA64 dele!) abre em `WebView` com
**JavaScript desligado**, **rede bloqueada** (http/https respondem
vazio, link nenhum sai daqui) e zoom ligado. É leitura de arquivo
local, não navegador.

### APK: oferecer instalar, sem instalar escondido

Tocar num `.apk` — dentro do app ou vindo de fora — oferece
**Instalar**, delegando pro **instalador do sistema**, que pede a
confirmação dele e do Lucas. Pra entregar o arquivo sem expor
`file://` (proibido no Android moderno), nasceu o `ApkProvider`: um
`ContentProvider` próprio, só leitura, só dentro do armazenamento
externo, fechado (`exported=false`) com permissão temporária só pro
instalador — é o papel do FileProvider do AndroidX, feito à mão
porque o app não usa biblioteca externa. Permissão nova:
`REQUEST_INSTALL_PACKAGES`; mesmo assim o Android pede a chavinha
"permitir desta fonte" na primeira vez, e o app guia até ela.
APK que veio de outro app (cópia no cache) não instala daqui: o app
orienta salvar na Download e tocar nele dentro do Arquivos.

### O que testar no celular (v0.10)

1. Instalar por cima da v0.9 (tudo preservado).
2. No WhatsApp, tocar num PDF: Arquivos da Raposa aparece no
   "abrir com"; escolher e marcar **sempre**. Voltar retorna pro
   WhatsApp.
3. Abrir o relatório AIDA64 (.htm) por dentro do app: lê com zoom,
   sem rede.
4. Tocar num .apk na Download/APKs: oferece instalar; primeira vez
   o Android pede "permitir desta fonte" — ligar e tocar de novo.

## v0.9 — pastas vazias, com revisão

O Lucas aprovou apagar as pastas vazias (as do RetroArch e afins),
mas pela regra dele **remoção passa pela revisão** — igual à
quarentena, diferente de mover/renomear, que anda direto com a
chavinha. Então a proposta da ponte ganhou uma ação nova:

```json
{"acao":"pasta-vazia","de":"Download/CamScanner"}
```

Do lado da Ahri: `ponte.py pastas-vazias "Download/CamScanner" [...]`
monta a proposta; ela espera no Revisar com caixinhas, mostrando
"Pasta vazia: caminho → Remover". E o Revisar ganhou o farejador
local **Pastas vazias** (ao lado de "Organizar arquivos"), que lista
as vazias do escopo pra ele revisar e remover sem a ponte.

As travas, valendo na chegada da proposta **e de novo na execução**
(o mundo pode ter mudado entre a proposta e o sim):

- Só sai pasta **vazia de verdade**: nenhum arquivo em toda a
  subárvore. Subpastas vazias dentro podem ir junto, numa remoção só.
- **Nunca pasta de topo do escopo** (Download, DCIM, RetroArch em si
  — só subpastas), nunca pasta oculta/quarentena, nunca com arquivo
  dentro. Link simbólico conta como conteúdo: na dúvida, não remove.
- Se a pasta **ganhou um arquivo** depois da proposta, a execução
  falha aquele item sem apagar nada.
- Remover pasta vazia **não anda direto** pelo `/mover`: o lote
  direto recusa, igual à quarentena.
- Cada pasta removida vira um registro no histórico (5º campo
  `pasta-vazia`), então **desfazer recria a estrutura** do jeitinho
  que ela era.

### O que testar no celular (v0.9)

1. Instalar por cima da v0.8 (escopo, código, quarentena e chavinha
   preservados).
2. Revisar → **Pastas vazias**: conferir a lista, desmarcar alguma,
   **Remover as marcadas**; depois **Desfazer** e ver as pastas
   voltarem.
3. Ponte ligada: a Ahri manda `ponte.py pastas-vazias ...`, a
   proposta aparece no Revisar e só anda com o sim nas caixinhas.

## v0.8 — visualizador calmo, sem propaganda

O Lucas cansou de depender de app cheio de anúncio pra ler um PDF,
um Word ou um Markdown. Agora tocar num arquivo abre ele **dentro
do Arquivos da Raposa**, só pra ler, tranquilo: topo compacto com
nome e Voltar, conteúdo ocupando o resto da tela, visual Noite das
Caudas. **Detalhes** mudou pro toque longo, junto com **Mandar pra
quarentena** (o menu ganhou Visualizar também). Tipo que o app
ainda não sabe mostrar cai nos detalhes, com aviso gentil. O
visualizador é **somente leitura**: não edita, não salva, não
extrai nada.

O que abre, e como (sem biblioteca externa — tudo é do próprio
Android/Java, pra continuar ensinável e leve):

- **PDF** — o `PdfRenderer` que já vem no Android desenha página a
  página, sob demanda, em thread de fundo com cache das últimas
  páginas. Lista rolável, indicador "página x/y" no topo, zoom de
  pinça e toque duplo em cada página.
- **Texto e Markdown** (.txt, .log, .md) — leitura com fonte
  confortável e texto selecionável. O Markdown passa por um
  parserzinho próprio (`Visualizador.markdownParaBlocos`): títulos,
  **negrito**, *itálico*, `código`, listas, citação e bloco de
  código viram blocos estilizados. Só o básico que aparece num
  README da vida — não é um motor de Markdown completo.
- **Imagem** (jpg, png, webp, gif, bmp) — tela cheia em fundo
  escuro, zoom de pinça, arrastar e toque duplo, com matriz
  própria. Foto gigante é decodificada reduzida (amostragem) pra
  não estourar a memória.
- **Word (.docx)** — docx é um ZIP com `word/document.xml` dentro;
  o app lê esse XML com `java.util.zip` e tira o texto dos
  parágrafos, marcando títulos pelos estilos Heading/Título.
  Formatação fina (tabela, imagem, cor) fica de fora: é pra ler o
  conteúdo, não pra substituir o Word.
- **CSV** — detecta o separador (`,` `;` ou tab), respeita aspas,
  mostra tabelinha rolável nos dois sentidos, primeira linha como
  cabeçalho.
- **Zip** — lista o que tem dentro, com tamanhos, **sem extrair**.
- **Áudio e vídeo** — player simples com os nativos do Android
  (`MediaPlayer`/`VideoView`): tocar/pausar, barrinha de progresso
  e controles. Formato que o Android não toca vira mensagem calma.

Limites pra nada travar: texto lê no máximo 2 MB e avisa se cortou
("mostrei só o começo"); CSV mostra até 200 linhas; zip lista até
500 itens na tela; PDF renderiza página a página, nunca o arquivo
inteiro de uma vez. Tudo em thread de fundo, e qualquer erro vira
mensagem calma com a máscara — nunca crash. A lógica pura mora em
`Visualizador.java` (sem Android) e é testada na JVM em
`testes/VisualizadorTeste.java`: parser Markdown, CSV com aspas,
docx mínimo montado na hora, lista de zip e o corte de texto
gigante.

### O que testar no celular (v0.8)

1. Instalar por cima da v0.7 (mesma chave; tudo preservado).
2. Tocar num PDF (ex.: os de Documents/PDFs): páginas rolam,
   indicador x/y acompanha, pinça e toque duplo ampliam.
3. Tocar num .md/.txt, numa imagem, num .docx, num .csv e num .zip:
   cada um abre calmo, sem sair do app. Voltar (botão e gesto)
   retorna pra lista.
4. Toque longo num arquivo: menu com Visualizar / Detalhes /
   Mandar pra quarentena. Tocar num .apk: aviso gentil + detalhes.
5. Áudio e vídeo: tocar, pausar, arrastar a barrinha; sair no meio
   para o som.

## v0.7 — mover/renomear direto, com chavinha

Regra nova aprovada pelo Lucas em 2026-12-23, depois dos primeiros
usos reais da ponte: revisar cada renomeação na aba Revisar era
burocracia demais pra uma coisa com volta. A regra ficou assim:

- **Mover e renomear: a Ahri faz direto, sem revisão** — novo
  endpoint `POST /mover` assinado, com lote de itens `de -> para`
  (sem campo `acao`; limite de 200, mesma validação da proposta:
  escopo, arquivo existe, destino fora de pasta oculta/quarentena,
  nunca pra cima de si mesmo, item inválido recusa o lote inteiro).
  Executa na hora com a mecânica segura de sempre — nunca
  sobrescreve (colisão ganha sufixo), cria a pasta do destino e
  registra a leva no histórico, então **desfazer continua valendo**.
  A resposta conta `feitos` e `falhas`, e o `/ping` passou a contar
  `moverDireto` e a `ultimaAcaoDireta` (título, feitos, quando).
- **Mas só com a chavinha ligada.** Nos Ajustes, no cartão da ponte:
  **"Ahri pode mover/renomear sem revisão"**, padrão **desligada**.
  Ligar é ampliar a permissão da Ahri, então pede a digital do
  Lucas (cancelar não muda nada — a chavinha só acende depois da
  digital); desligar é reduzir, então é livre e na hora. Com ela
  desligada, `POST /mover` responde **403** e nada acontece. A
  permissão é do Lucas, não da Ahri: ela não liga a própria
  chavinha.
- **Quarentena continua revisando.** Mandar pra quarentena pela
  ponte segue somente por proposta na aba Revisar, com caixinhas —
  item `quarentena` dentro do `/mover` recusa o lote inteiro com
  400. E **apagar de vez continua só o Lucas, com digital**, na aba
  Quarentena. A proposta revisável continua existindo inteira, pra
  quando a chavinha estiver desligada ou a Ahri quiser revisão.

Do lado da Ahri, o `ponte.py` ganhou `mover-direto "de" "para"` e
`mover-direto-lote arquivo.json`; o 403 da chavinha desligada vira
mensagem clara em português, sem repetir o pedido.

### O que testar no celular (v0.7)

1. Instalar por cima da v0.6.1 (mesma chave; tudo preservado).
   Ajustes → cartão da ponte: a chavinha nova aparece **desligada**.
2. Ligar a ponte e a Ahri tentar `ponte.py mover-direto` com a
   chavinha desligada: tem que voltar o aviso de desligada e nada
   se mover.
3. Ligar a chavinha (pede digital; cancelar mantém desligada).
   Ahri renomeia/move um arquivo de teste direto daqui — sem passar
   pelo Revisar — e o desfazer da última leva traz de volta.
4. Ahri manda proposta de quarentena: continua esperando no
   Revisar, como sempre. Desligar a chavinha: livre, sem digital.

## v0.6.1 — a ponte não cochila mais

No teste real da v0.6, a proposta chegou e foi aprovada — e depois os
chamados da Ahri pararam de alcançar o app, mesmo com o cartão dizendo
"ligada até 12:32". Lucas perguntou se ia ter que religar tudo toda
vez. A resposta tinha que ser não:

- **A ponte saiu da tela e mora num serviço em primeiro plano**
  (`PonteService`). Antes o servidor vivia na `MainActivity`: trocar
  de app, apagar a tela ou o Android destruir a tela podia matar a
  sessão em silêncio. Agora quem manda é o serviço; a tela só reflete
  o estado real (`PonteSessao`, compartilhado entre os dois).
- **Por que a notificação:** é o trato do Android — um serviço que
  continua trabalhando em segundo plano precisa se anunciar numa
  notificação discreta. Em troca, o sistema não mata o processo no
  meio da sessão. A notificação mostra "Ponte com a Ahri ligada até
  HH:MM", tem botão **Desligar** e tocar nela abre o app. A permissão
  de notificação é pedida ao ligar a ponte pela primeira vez; se
  negar, a ponte funciona igual, só com a notificação oculta.
- **Pode trocar de app:** a sessão continua sendo de 30 minutos com
  digital pra ligar — só o prazo, o botão Desligar (Ajustes ou
  notificação) ou forçar parada encerram. Fechar a tela do app não
  desliga mais.
- **Accept resiliente:** um erro transitório ao aceitar conexão não
  mata mais o servidor em silêncio — ele espera meio segundo e
  continua; se o socket fechar com a sessão ativa, tenta reabrir o
  bind até 3 vezes. A linha "Última visita" continua contando a
  verdade.
- **`ponte.py` com retry gentil:** erro de conexão tenta de novo até
  3 vezes (esperando 2s, depois 5s), cada tentativa assinada do zero.
  Resposta 4xx do app não repete — é resposta de verdade, não
  tropeço de rede.

Permissões novas, com justificativa: `FOREGROUND_SERVICE` +
`FOREGROUND_SERVICE_DATA_SYNC` (o serviço da ponte, tipo `dataSync`)
e `POST_NOTIFICATIONS` (a notificação discreta do trato acima).

### O que testar no celular (v0.6.1)

1. Instalar por cima da v0.6 (mesma chave; escopo, histórico, código e
   quarentena preservados).
2. Ajustes → **Ligar ponte** com a digital: aceitar a permissão de
   notificação quando ela pedir. Conferir a notificação "Ponte com a
   Ahri ligada até HH:MM" e o cartão dizendo "Pode trocar de app".
3. **Trocar de app e apagar a tela** por uns minutos. Ahri chama
   `ponte.py ping` e `ponte.py lista Download/PDFs` daqui — tem que
   responder sem o Lucas tocar em nada.
4. Desligar pela notificação, conferir que o cartão volta a
   "Desligada" e que o ping para de responder.

## v0.6 — proposta pela ponte + quarentena

A ponte provou o caminho na v0.5.2 (ping e lista no celular de
verdade). Agora a Ahri ganha as mãos — mas mãos que **propõem**, não
que mandam:

- **Proposta não é ordem.** A Ahri manda `POST /proposta` assinado
  (o corpo entra na assinatura, então ninguém troca item no caminho)
  com uma lista de `mover` (de → para) e `quarentena` (de). A
  proposta espera no topo da aba **Revisar**, cartão "Proposta da
  Ahri", com caixinhas marcadas — **a caixinha é o sim do Lucas**,
  item a item. "Fazer os N marcados" executa só os marcados;
  "Recusar proposta" não move nada. O organizador local continua
  existindo separado, embaixo.
- **Validação na chegada e na execução.** Origem e destino dentro do
  escopo, origem é arquivo que existe, destino nunca em pasta oculta
  nem na quarentena, nunca pra cima de si mesmo, limite de 200 itens.
  Um item inválido recusa a proposta **inteira** (400 com os
  problemas) — nada fica pendente pela metade. Uma proposta
  aguardando por vez: a segunda recebe 409 e a Ahri espera a decisão.
  A proposta aguardando é persistida num arquivo interno e sobrevive
  fechar o app; o selo "Revisar •" e um toast discreto avisam que
  chegou, sem roubar a tela.
- **Estado pra Ahri consultar.** `GET /proposta` conta como a última
  terminou: `nenhuma | aguardando | executada | recusada`, com total,
  feitos, falhas e quando. Executar registra cada movimento no
  histórico — **desfazer a última leva** funciona também pra proposta,
  inclusive tirar da quarentena de volta.
- **Quarentena é lixeira com volta.** Pasta oculta na raiz
  (`.arquivos-raposa-quarentena/`, criada sob demanda) + metadados
  internos (origem, data, tamanho). A aba **Quarentena** lista tudo:
  **Restaurar** num toque (volta pra origem, nunca sobrescreve —
  colisão ganha sufixo `(1)`), **Apagar de vez** e **Esvaziar
  quarentena** só com confirmação mostrando nome/tamanho **e a
  digital do Lucas**. Toque longo num arquivo do Início também manda
  pra quarentena, com confirmação. A ponte nunca enxerga a
  quarentena: pasta oculta, fora do escopo, `/lista` recusa.
- **Apagar não existe na ponte.** Não há endpoint de apagar nem ação
  `apagar` na proposta — quarentena é o máximo que a Ahri pede, e
  esvaziar ela é decisão do Lucas com o celular na mão.

Do lado da Ahri, o `ponte.py` ganhou `proposta arquivo.json`,
`quarentena "pasta/arquivo" [...]`, `mover "de" "para"` e `estado`.

### Roteiro de teste (v0.6)

1. Instalar por cima da v0.5.2 e abrir (escopo, histórico e código
   de pareamento preservados). Aba Quarentena mostra "Nada na
   quarentena".
2. **Ajustes → Ligar ponte** com a digital, Tailscale ligado, app
   aberto. A Ahri manda a proposta de quarentena do APK solto da
   Download (`ponte.py quarentena "Download/Arquivos da Raposa
   v0.5.2.apk"`).
3. Toast "Chegou uma proposta da Ahri" + selo na aba Revisar. Abrir
   **Revisar**: cartão da Ahri no topo, item marcado, origem →
   Quarentena. Tocar **Fazer os 1 marcados**.
4. Conferir: o APK sumiu da Download e apareceu na aba
   **Quarentena**, com origem, data e tamanho. A Ahri consulta
   `ponte.py estado` e vê `executada`, feitos 1.
5. Na Quarentena, **Restaurar**: o APK volta pra Download. Mandar de
   novo (toque longo nele no Início → Mandar pra quarentena) e então
   **Apagar de vez**: confirmação + digital, e ele some pra sempre.
6. Opcional: pedir outra proposta e tocar **Recusar proposta** —
   nada se move e o estado vira `recusada`.

## v0.5.2 — IPv6 da tailnet + diagnóstico

Teste real da v0.5.1 (2026-12-23): a conexão da Ahri passou a ser
aceita e resetada **imediatamente**, sem resposta — assinatura do
filtro de origem fechando a porta. O tráfego pode chegar com o
endereço **IPv6 da tailnet** (`fd7a:115c:a1e0::/48`, a faixa que o
Tailscale usa), que o filtro ainda não conhecia. Correção: o filtro
aceita também essa faixa (loopback e 100.64.0.0/10 seguem valendo; o
resto continua recusado sem resposta).

E pra nunca mais depurar no escuro, o cartão **Ponte com a Ahri**
ganhou uma linha de diagnóstico: **"Última visita: HH:MM ·
aceita/recusada"** — se recusar, mostra o endereço recusado (é
endereço da rede do Lucas, sem segredo nenhum; código e arquivos
nunca aparecem ali). A linha atualiza sozinha a cada poucos segundos
com a ponte ligada e ao abrir os Ajustes.

## v0.5.1 — correção da ponte

Teste real da v0.5 (2026-12-23): Tailscale conectado, ponte ligada,
mas o chamado da Ahri nunca chegava ao app. Aprendizado: **no Android
o Tailscale roda em userspace e entrega as conexões de entrada da
tailnet via localhost** (127.0.0.1/::1), não no endereço 100.x do
tun — o socket preso só naquele IP escutava numa porta onde ninguém
batia. Correção: o servidor escuta em todas as interfaces
(dual-stack, inclui loopback) e um **filtro de origem** só atende
quem vem de loopback ou da faixa Tailscale (100.64.0.0/10); qualquer
outra origem — alguém no Wi-Fi da casa, por exemplo — é fechada sem
resposta. Assinatura HMAC, escopo e sessão com digital seguem iguais.

## v0.5 — a ponte local com a Ahri

O Lucas quis a integração com a Ahri **sem workers.dev e sem relay
público**: é coisa dele, pessoal, não vai passar pra ninguém. E o
caminho local já existia — o celular e o PC dele já estão na rede
privada do **Tailscale**, e a Ahri também. Então a ponte é direta:

- **A estrada é o Tailscale.** Ele coloca celular, PC e Ahri na mesma
  rede privada, como se estivessem na mesma casa, e cifra o caminho com
  WireGuard. Ninguém de fora enxerga essa rede, e o app não ganha
  endereço público nenhum.
- **A portinha é do app.** Com a ponte ligada, o Arquivos da Raposa abre
  um servidorzinho HTTP próprio (`PonteServidor.java`, sem biblioteca)
  na porta 8765 (bind e filtro de origem: ver v0.5.1 acima). Ponte desligada = portinha fechada, servidor nem existe.
- **Ligar pede digital e tem prazo.** A sessão dura 30 minutos, desliga
  sozinha, pode desligar na mão, e fechar o app desliga também (o estado
  mora só na memória). Nesta fatia não há serviço em segundo plano:
  durante o teste, o app fica aberto.
- **O código de pareamento prova quem bate.** O app gera um código
  `XXXX-XXXX-XXXX-XXXX` (sem letras que se confundem) e o Lucas passa
  pra Ahri no chat. Cada pedido dela vem assinado com HMAC-SHA256
  derivado do código, com carimbo de tempo (janela de 5 minutos) e um
  nonce de uso único — um pedido capturado não pode ser repetido.
  Como o WireGuard já cifra a estrada, a assinatura basta pra provar a
  identidade; não precisamos de uma segunda cifra por cima.
- **Somente leitura, por enquanto.** A ponte responde `GET /ping`,
  `GET /escopo` e `GET /lista?pasta=...` — e a lista só enxerga dentro
  das pastas autorizadas do escopo, com o caminho canonicalizado pra
  `..` e link simbólico não escaparem. Mover pela ponte e quarentena
  são as próximas fatias, sempre com proposta e o sim do Lucas.

### Por que a permissão INTERNET, se é tudo local?

Porque o Android exige `INTERNET` pra abrir **qualquer** socket, até um
que só escuta na rede privada. A permissão é o nome que o sistema dá
pra "pode usar rede" — quem decide onde a portinha escuta é o app, e
aqui ela só atende origem loopback/Tailscale, só com a sessão ligada.

Permissões finais: `MANAGE_EXTERNAL_STORAGE` + `USE_BIOMETRIC` +
`INTERNET`. Nada além disso.

### Roteiro de teste (v0.5.2)

1. Instalar por cima da versão anterior e abrir (escopo e histórico preservados).
2. **Ajustes → Ponte com a Ahri**: conferir o código de pareamento,
   tocar em **Copiar código** e mandar pra Ahri no chat.
3. Conferir o Tailscale ligado no celular e tocar em **Ligar ponte** —
   pede digital e mostra "Ligada até HH:MM". Na tela principal aparece
   o selo curto **Ponte ligada · N min**.
4. Manter o app aberto. A Ahri chama o `ping` e depois a `lista` da
   Download pelo cliente dela (`ponte.py`) e mostra o resultado no chat.
5. **Desligar ponte** (ou esperar os 30 minutos): a Ahri não alcança
   mais o app. Gerar um código novo invalida o anterior na hora.

## v0.4 — tela principal enxuta (anterior)

O Lucas testou a v0.3.1: a digital funcionou e ele organizou tudo. O
problema era outro: texto demais no topo da página principal roubava o
espaço da lista, que ficava pequena e ruim de rolar. A v0.4 não muda
nenhuma função — só devolve a tela pra lista:

- **Topo numa faixa só**: máscara pequena, título numa linha, caminho
  atual (`Raiz`, `Download › PDFs`) com selo curto de escopo ao lado.
  Tocar no caminho volta à raiz.
- **Contadores numa linha**: `12 pastas · 34 arquivos · 210 MB`, sem os
  três cartões grandes.
- **Ações numa linha fina**: **Organizar**, **Desfazer** (só quando há
  leva pra desfazer) e **Atualizar** (relê a pasta atual). Busca e
  ordenação dividem a linha seguinte.
- **Explicações fora da tela principal**: o cartão "Sobre o app" mora no
  fim da lista de **Ajustes**, como manda o padrão da casa.
- **Na raiz, cada pasta mostra quantos itens tem dentro** (contagem
  simples, sem entrar nas subpastas, feita fora da thread da tela).
- Revisar e Ajustes também perderam os textos longos do topo; a barra
  inferior ficou mais fina.

Roteiro de teste curto:

1. Instalar por cima da v0.3.1 e abrir: a lista ocupa quase a tela toda.
2. Entrar numa pasta e tocar no caminho (`⌂ Download`) pra voltar à raiz.
3. Na raiz, conferir a contagem de itens em cada pasta.
4. **Atualizar** relê a pasta; **Organizar** abre a proposta como antes.
5. Ajustes: rolar até o fim e ver o cartão **Sobre o app**.

## v0.3.1 — correção do crash da digital

Na v0.3, tocar em **Autorizar todas as pastas** (ou ligar uma pasta nos
Ajustes) crashava o app na hora no celular do Lucas. Causa: o manifesto
não declarava `USE_BIOMETRIC`, e sem essa permissão o Android lança
`SecurityException` quando o app chama o prompt de digital
(`BiometricPrompt.authenticate()`).

Correção em duas camadas:

1. `USE_BIOMETRIC` entrou no manifesto. É permissão **normal**: o Android
   concede na instalação, sem prompt nem chavinha pro usuário — ela só
   autoriza o app a *pedir* a digital; quem confirma continua sendo você.
2. O fluxo de autenticação inteiro ficou blindado com `try/catch`: se o
   prompt de digital falhar por qualquer motivo, o app cai pra confirmação
   explícita em diálogo em vez de crashar. Cancelar continua sem mudar o
   escopo.

Permissões finais: `MANAGE_EXTERNAL_STORAGE` + `USE_BIOMETRIC`. Sem
internet. Reteste: Ajustes → **Autorizar todas as pastas** → deve pedir a
digital (ou a credencial do aparelho) e só então autorizar.

## v0.3 — botão de organizar + fatia 1 completa

O Lucas liberou o acesso a todos os arquivos e pediu pra completar a
fatia 1 com um **botão de organizar**. Continua tudo local e
determinístico: sem internet, sem ponte com a Ahri ainda. Quem organiza é
uma regra simples dentro do próprio app — e só depois do seu sim.

### Como o organizador decide

Ao tocar em **Organizar arquivos** (ou na aba **Revisar**), o app escaneia
**só as pastas autorizadas do escopo** (padrão: Download) e monta uma
**proposta**: para cada arquivo **solto no topo** de uma pasta autorizada
(sem recursão, sem pastas, sem ocultos), propõe mover pra uma subpasta de
categoria **dentro da mesma pasta**, escolhida só pela extensão:

| Extensões | Subpasta |
|---|---|
| pdf | `PDFs` |
| jpg jpeg png gif webp heic bmp svg | `Imagens` |
| mp4 mkv mov avi webm | `Vídeos` |
| mp3 ogg wav flac m4a aac opus | `Áudios` |
| doc docx txt md rtf odt | `Documentos` |
| xls xlsx csv ods | `Planilhas` |
| ppt pptx odp | `Apresentações` |
| zip rar 7z tar gz | `Compactados` |
| apk | `APKs` |
| epub mobi | `Livros` |
| qualquer outra / sem extensão | `Outros` |

A regra mora em `Organizador.java`, separada do Android de propósito:
lógica pura dá pra testar fora do celular (e foi testada: categorias,
maiúsculas, sem extensão e colisão de nome).

### Proposta + sim antes de mover

A tela **Revisar** mostra a lista com caixinha por item (começa tudo
marcado), nome, tamanho e o caminho `Download → Download/PDFs`. Dá pra
desmarcar o que não quer, **Marcar tudo / Desmarcar tudo**, e o contador
mostra "N de M marcados". **Agora não** volta sem mexer em nada. Se não
houver arquivo solto nas pastas autorizadas, aparece a máscara com
"Tudo organizado por aqui".

Por que esse ritual? Porque mover arquivo dos outros sem mostrar a lista
é o caminho mais rápido pra perder a confiança (e um arquivo). A proposta
é barata; o arrependimento, não.

### Nunca sobrescrever, nunca apagar

Ao executar (só os marcados, em thread separada pra tela não travar):

- A subpasta de categoria é criada se não existir.
- O mover usa `renameTo` (mesmo volume, instantâneo). Se falhar, copia,
  confere o tamanho e **só então** apaga a origem — essa é a única
  exclusão que o organizador faz, e é a origem de um mover confirmado.
- **Colisão de nome nunca sobrescreve**: se `Download/PDFs/boleto.pdf`
  já existe, o novo vira `boleto (1).pdf`, depois `(2)`, e assim vai.
- A trava de escopo é conferida **de novo na hora de mover**: origem fora
  de pasta autorizada não é tocada, vira falha listada no resultado.
- Cada movimento (origem, destino, hora) é registrado num arquivo interno
  do app (`historico.tsv` na pasta privada dele).

O resultado mostra "X arquivos organizados" com o carimbo da máscara e,
se algo falhar, a lista do que não deu e o motivo curto.

### Desfazer a última organização

Enquanto houver uma leva registrada, o botão **Desfazer última
organização** aparece no Início e na tela Revisar. Ele reverte os
movimentos da última leva, de trás pra frente, com a mesma regra de nunca
sobrescrever (se o lugar original foi ocupado, volta como `nome (1).ext`)
e remove as subpastas de categoria que ficarem vazias. Arquivo que já não
está no destino é simplesmente ignorado.

### Navegação completa

- **Busca** na pasta atual: filtra a lista pelo nome, sem sair da pasta.
  O teclado usa `adjustResize`, então a lista encolhe em vez de quebrar.
- **Ordenação** tocável: Nome → Data → Tamanho (pastas sempre primeiro),
  guardada em SharedPreferences.
- Tocar num arquivo abre os **detalhes**: tipo, tamanho, data, caminho
  relativo à raiz e se está dentro ou fora do escopo.
- Em **Ajustes**, o botão **Autorizar todas as pastas** liga o escopo
  inteiro de uma vez — com a mesma digital de ampliar, porque a escolha
  continua sendo do Lucas.

### O que testar no celular (v0.3)

1. Instalar por cima da v0.2 (mesma chave; escopo e dados preservados).
2. Início: buscar um nome conhecido na raiz e dentro da Download;
   trocar a ordenação (Nome/Data/Tamanho) e conferir; tocar num arquivo
   e ver os detalhes.
3. Tocar **Organizar arquivos**: a proposta lista só os arquivos soltos
   da Download (se o escopo estiver só nela), cada um com destino
   `Download/<Categoria>`. Desmarcar um de propósito.
4. **Organizar os N marcados**: conferir no Início que as subpastas
   (PDFs, Imagens…) nasceram dentro da Download com os arquivos certos,
   e que o desmarcado ficou solto.
5. Organizar de novo: agora a proposta só traz o que ficou solto (o
   desmarcado). Marcar e organizar; se já existir um arquivo com o mesmo
   nome na categoria, o novo entra como `nome (1).ext`.
6. **Desfazer última organização**: os arquivos da última leva voltam
   pro topo da Download e a subpasta que esvaziar some.
7. Ajustes → **Autorizar todas as pastas**: pede digital; depois a
   proposta passa a olhar todas as pastas da raiz. Desligar as que não
   quiser continua livre, sem digital.

## v0.2 — acesso desde a raiz, com escopo controlado

Só leitura ainda: nada é movido, renomeado ou apagado, e o app continua sem
internet. O que mudou foi o **modelo de acesso**.

### Por que o SAF da v0.1 não serviu

Na v0.1 usávamos o **SAF** (Storage Access Framework), o seletor oficial de
pastas do Android: você tocava numa pasta e o sistema entregava só ela ao
app, sem permissão nenhuma. Bonito no papel — mas desde o Android 11 o
seletor **bloqueia justamente três lugares**: a raiz do armazenamento
interno, a raiz do cartão e a pasta **Download**. Ou seja, a bagunça mora
na Download e o SAF não deixava nem apontar pra ela. Foi o que o Lucas
esbarrou ao testar.

### MANAGE_EXTERNAL_STORAGE: a chavinha nas configurações

A saída é a permissão especial `MANAGE_EXTERNAL_STORAGE`, a mesma dos
gerenciadores de arquivos: nas configurações do Android ela aparece como
**"Acesso a todos os arquivos"**, uma chavinha que só você liga, fora do
app. Com ela ligada, o app lista desde a raiz do armazenamento interno
(`Environment.getExternalStorageDirectory()`) usando `java.io.File` — o
jeito clássico de ler pastas, caminho de verdade no disco.

Detalhes importantes:

- É a **única** permissão do app. Sem `INTERNET`: ele não fala com ninguém.
- O app pergunta ao sistema se a chavinha está ligada com
  `Environment.isExternalStorageManager()` (Android 11+). Se não estiver,
  mostra o botão que abre direto a tela certa das configurações
  (`ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`) e, quando você volta
  (`onResume`), reverifica e já lista.
- Mesmo com acesso total, o Android continua protegendo as pastas privadas
  dos outros apps (`Android/data` de terceiros) e a raiz do sistema. A
  "raiz" aqui é a do armazenamento interno: Download, DCIM, Documents…
- Itens ocultos (nome começando com `.`) não aparecem nesta versão.

### Escopo controlado: a chave abre a casa, você escolhe os cômodos

Acesso total é poder demais pra deixar solto, então o app tem uma regra
própria: o **escopo** é o conjunto de pastas de primeiro nível onde a Ahri
poderá agir nas próximas fatias. Por padrão, só **Download**.

- Na raiz, cada pasta mostra o selo **autorizada** ou **fora do escopo**.
- Dentro de uma pasta, o cartão de status diz se você está dentro ou fora
  do escopo (vale o primeiro pedaço do caminho: `Download/Livros` está
  dentro porque `Download` está autorizada).
- Você, dono do celular, navega e vê tudo. O escopo não esconde nada de
  você — ele marca onde a **Ahri** poderá mexer depois.
- O escopo fica guardado em **SharedPreferences** (um arquivinho
  chave/valor do próprio app).

### Ajustes + digital para ampliar

A aba **Ajustes** lista as pastas de primeiro nível com um interruptor
cada. **Desligar** (reduzir o escopo) é livre. **Ligar** (ampliar) pede
autenticação: o `BiometricPrompt` do próprio Android (digital ou
credencial do aparelho — PIN/padrão/senha). Ampliar a área onde outra
"pessoa" pode mexer é decisão séria, então pede a sua digital; encolher,
nunca. Se o aparelho não tiver digital nem credencial, o app mostra uma
confirmação explícita explicando o que vai acontecer.

Revisar e Quarentena continuam "Chega numa próxima fatia".

### O que testar no celular (v0.2)

1. Instalar por cima da v0.1 (mesma chave, dados preservados).
2. Abrir: cartão "Falta liberar o acesso" + botão
   "Liberar acesso a todos os arquivos".
3. Tocar no botão → ligar a chavinha nas configurações → voltar: a raiz
   já aparece listada, pastas primeiro, com selo de escopo (Download
   "autorizada", o resto "fora do escopo").
4. Entrar na Download: status "Dentro do escopo autorizado", contadores
   e lista batendo com a realidade. Voltar sobe um nível; "Voltar à raiz"
   volta direto.
5. Entrar numa pasta fora do escopo (DCIM, por exemplo): status "Fora do
   escopo", mas a lista aparece normalmente.
6. Ajustes: desligar a Download (sem digital) e ligar de novo — agora sim
   pede digital/credencial. Ligar outra pasta também pede; cancelar não
   muda nada.
7. Fechar e reabrir: escopo lembrado, sem pedir a chavinha de novo.

## Como construir

Sem Gradle, no padrão da casa (aapt2 → javac → d8 → zipalign → apksigner),
com JDK/SDK em `~/workspace/tools`:

```bash
./build.sh
```

O APK sai em `~/workspace/your_files/arquivos-da-raposa/ArquivosDaRaposa-v0.6.1.apk`.
A chave de assinatura é própria deste app (`arquivos-da-raposa.keystore` +
`keystore.properties`) e **nunca** deve ser publicada nem compartilhada —
é ela que prova que as próximas versões são do mesmo app e instalam por
cima sem perder dados.

## Estrutura

- `AndroidManifest.xml` — package `com.lucas.arquivosdaraposa`:
  `MANAGE_EXTERNAL_STORAGE` + `USE_BIOMETRIC` + `INTERNET` (a portinha
  local da ponte; ver v0.5) + `FOREGROUND_SERVICE` +
  `FOREGROUND_SERVICE_DATA_SYNC` + `POST_NOTIFICATIONS` (o serviço da
  ponte; ver v0.6.1).
- `src/com/lucas/arquivosdaraposa/MainActivity.java` — Início + Revisar +
  Ajustes, programática (sem androidx, só o `android.jar`).
- `src/com/lucas/arquivosdaraposa/Organizador.java` — as regras de
  categoria e de nome livre, sem Android (testável na JVM).
- `src/com/lucas/arquivosdaraposa/PonteProtocolo.java` — código de
  pareamento, assinatura HMAC, anti-replay e a trava de escopo da
  ponte, sem Android (testável na JVM).
- `src/com/lucas/arquivosdaraposa/PonteServidor.java` — o servidorzinho
  HTTP da ponte (`/ping`, `/escopo`, `/lista`, `POST`/`GET /proposta`).
- `src/com/lucas/arquivosdaraposa/PonteService.java` — o serviço em
  primeiro plano onde a ponte mora (notificação + prazo + Desligar).
- `src/com/lucas/arquivosdaraposa/PonteSessao.java` — o estado
  compartilhado da ponte entre serviço e tela (servidor, prazo,
  proposta), sem a tela precisar existir.
- `src/com/lucas/arquivosdaraposa/PonteProposta.java` — formato,
  validação e persistência da proposta da Ahri, sem Android.
- `src/com/lucas/arquivosdaraposa/Quarentena.java` — metadados da
  quarentena (a lixeira com volta), sem Android.
- `src/com/lucas/arquivosdaraposa/Visualizador.java` — a lógica pura
  do visualizador (tipo por extensão, Markdown/CSV/docx/zip em
  blocos), sem Android.
- `testes/PonteTeste.java` — testes da lógica da ponte na JVM; o vetor
  de assinatura confere com o `ponte.py` do lado da Ahri.
- `testes/VisualizadorTeste.java` — testes do visualizador na JVM
  (Markdown, CSV, docx mínimo, zip, limite de texto).
- `res/drawable-nodpi/` — `fundo_caudas.webp` (fundo aprovado) e
  `mascara.png` (máscara oficial).
- `res/mipmap-*/ic_launcher.png` + `res/mipmap-anydpi-v26/` — ícone
  adaptativo da v0.12: raposinha espiando sobre a pasta âmbar.

## Histórico

- **v0.3** — botão de organizar local (proposta com caixinhas, categorias,
  nunca sobrescrever/apagar, desfazer) + busca/ordenação/detalhes. Crash
  ao autorizar pastas nos Ajustes por faltar `USE_BIOMETRIC`; corrigido e
  blindado na v0.3.1.

- **v0.2** — raiz com escopo controlado (ver seção acima). O Lucas liberou
  o acesso total e pediu a fatia 1 completa com botão de organizar.

- **v0.1** — fatia 1 com SAF (seletor oficial, nenhuma permissão). O Lucas
  testou, esbarrou no bloqueio da raiz/Download e pediu acesso desde a
  raiz com escopo controlado. O código do SAF foi removido na v0.2 pra
  manter tudo ensinável.

## Próximas fatias (desenho aprovado)

A ponte local pelo Tailscale (v0.5) substituiu o relay público que
estava desenhado antes — decisão do Lucas: nada de workers.dev, é coisa
pessoal dele. Daqui pra frente:

5. Duplicados e arquivos grandes, com proposta de quarentena.
6. Renomear/criar pasta e documento pela ponte, sempre proposta
   primeiro. (Serviço em primeiro plano pra ponte sobreviver trocar
   de app: feito na v0.6.1.)
