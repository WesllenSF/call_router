# Registro de bugs

Todo bug encontrado recebe um número (BUG-NNN) e é registrado aqui com: onde apareceu,
sintoma, causa e correção. Cada bug tem um **teste de regressão** em
`app/src/test/java/com/fortlink/callrouter/regression/` (`Bug<NNN>...Test.kt`) que falha se o
bug voltar. Quando o bug só aparece no aparelho, o item traz também o roteiro de verificação manual.

Rodar todos os testes (unitários + regressão):

```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-17"; .\gradlew.bat testDebugUnitTest
```

Ou simplesmente `.\scripts\testes.ps1`. Para incluir os testes de interface no celular conectado
(bugs visuais, pasta `app/src/androidTest/.../regression/`): `.\scripts\testes.ps1 -Aparelho`.
O script instala e roda os testes com `am instrument` — **não** use `gradlew connectedAndroidTest`,
que desinstala o app no fim e apaga a conta SIP e os ajustes do celular.

---

<!-- Novos bugs abaixo, do mais antigo para o mais novo. Modelo:

## BUG-NNN — título curto
- **Onde:** tela / componente / aparelho
- **Sintoma:** o que o usuário via
- **Causa:** por que acontecia
- **Correção:** o que foi mudado (arquivos)
- **Teste de regressão:** `regression/BugNNN...Test.kt`
- **Status:** corrigido em <data>
-->

## BUG-001 — Sugestões de contato cortadas no teclado
- **Onde:** aba Teclado, lista de sugestões que aparece ao digitar (Moto G10, Android 11).
- **Sintoma:** ao digitar "190", a terceira sugestão aparecia cortada pela metade no topo e não
  dava para rolar até ela.
- **Causa:** as sugestões ficavam numa `Column` fixa alinhada embaixo; quando não cabiam no
  espaço entre o painel de rotas e o número, o excesso era simplesmente cortado.
- **Correção:** `SuggestionList` virou `LazyColumn(reverseLayout = true)` — rolável, com a melhor
  sugestão junto ao número digitado; limite subiu de 3 para 8 sugestões
  (`ui/dialer/DialerScreen.kt`).
- **Teste de regressão:** `androidTest/.../regression/Bug001SugestoesCortadasTest.kt` (aparelho).
- **Status:** corrigido em 07/12/2026.

## BUG-002 — Contatos com nome iniciado por símbolo agrupados em "#"
- **Onde:** aba Contatos.
- **Sintoma:** contatos salvos como "(Apelido) Nome Sobrenome" apareciam todos sob o cabeçalho
  "#", embora o avatar mostrasse a letra certa.
- **Causa:** o cabeçalho usava o primeiro *caractere* do nome ("("), e o avatar a primeira
  *letra*. Além disso, o Android ordena pelo primeiro caractere, então só corrigir a letra faria
  o cabeçalho "A" aparecer duas vezes.
- **Correção:** `PhoneNumbers.indexLetter` usa a primeira letra; nova
  `PhoneNumbers.sortedForIndex` reordena a lista pela letra do índice ("#" no fim)
  (`util/PhoneNumbers.kt`, `ui/contacts/ContactsScreens.kt`).
- **Teste de regressão:** `test/.../regression/Bug002IndiceContatosTest.kt` (JVM).
- **Status:** corrigido em 07/12/2026.

## BUG-003 — Botão "+" cobria o botão de ligar dos últimos contatos
- **Onde:** aba Contatos, fim da lista.
- **Sintoma:** mesmo rolando até o fim, o botão flutuante "+" (novo contato) ficava em cima do
  ícone de ligar do último contato — não dava para tocar nele.
- **Causa:** a `LazyColumn` não tinha espaço extra no fim para o botão flutuante.
- **Correção:** `contentPadding = PaddingValues(bottom = 96.dp)` na lista
  (`ui/contacts/ContactsScreens.kt`).
- **Teste de regressão:** `androidTest/.../regression/Bug003BotaoNovoContatoTest.kt` (aparelho).
- **Status:** corrigido em 07/12/2026.

## BUG-004 — Texto encostado na chave liga/desliga em Ajustes
- **Onde:** Ajustes → Roteamento → "SIP pelos dados móveis".
- **Sintoma:** a explicação terminava colada na chave (sem folga), difícil de ler.
- **Causa:** `Row` com o texto em `weight(1f)` e a `Switch` logo em seguida, sem espaçamento.
- **Correção:** componente `SwitchRow` com `Spacer(12.dp)` antes da chave
  (`ui/settings/SettingsScreen.kt`).
- **Teste de regressão:** `androidTest/.../regression/Bug004TextoEncostaNaChaveTest.kt` (aparelho).
- **Status:** corrigido em 07/12/2026.

## BUG-005 — Registro SIP desistia na primeira falha
- **Onde:** motor SIP (`SipManager`), encontrado testando com um servidor que não responde.
- **Sintoma:** se o PABX não respondia (reinício, queda de internet), o status ficava em
  "Falha: io error" para sempre: o app só tentava registrar de novo quando o Wi-Fi caía e
  voltava. Nesse meio-tempo chamadas SIP não chegavam e o roteamento nunca usava o SIP.
- **Causa:** o Linphone não repete o REGISTER depois de um erro de rede (`IOError`); o app não
  tinha nenhuma política de nova tentativa. A mensagem também era o texto técnico do Linphone.
- **Correção:** nova classe `sip/RegistrationRetry.kt` (esperas de 30 s, 1, 2, 4 e no máximo
  5 min; zera ao registrar; não repete senha recusada) ligada ao `SipManager`, que chama
  `refreshRegisters()` só se ainda houver Wi-Fi. Mensagens em português ("Servidor SIP não
  responde — nova tentativa em 30s").
- **Verificado no aparelho:** falha às 13:27:58, nova tentativa às 13:28:28, depois espera de 1 min.
- **Teste de regressão:** `test/.../regression/Bug005RegistroSemNovaTentativaTest.kt` (JVM).
- **Status:** corrigido em 07/12/2026.

## BUG-006 — Cartão "Chip" mostrava uma barra de sinal a mais
- **Onde:** aba Teclado, cartões de rota (e diálogo "Ligar para…").
- **Sintoma:** o cartão mostrava "3/4" enquanto o motivo da rota dizia "Sinal do chip bom (2/4)".
- **Causa:** a qualidade do chip é `barras × 25` (2 barras = 50), mas a conversão de volta para
  barras usava `q < 50 → 2`, `q < 75 → 3`… então 50 virava 3.
- **Correção:** a conversão foi para `Quality.bars` (núcleo testável) arredondando para cima:
  `(q + 24) / 25` (`routing/Routing.kt`, `ui/common/Components.kt`).
- **Teste de regressão:** `test/.../regression/Bug006BarrasDoChipTest.kt` (JVM).
- **Status:** corrigido em 07/12/2026.

## BUG-007 — Selo "Chip"/"SIP" com contraste baixo
- **Onde:** tela de ligação (selo "SIP" no topo), lista de Recentes e o texto "via …" do teclado.
- **Sintoma:** o selo "SIP" era quase ilegível na tela de ligação (azul escuro sobre verde escuro);
  no tema claro o laranja do "Chip" sobre fundo branco também ficava fraco.
- **Causa:** o texto usava a cor "pura" da rota em qualquer fundo; contraste medido ≈ 2,5:1
  (o mínimo recomendado para texto é 4,5:1).
- **Correção:** `badgeColors(route, onDark)` escolhe um tom claro no fundo escuro e um tom escuro
  no fundo claro; `RouteBadge` recebe `onDark` (a tela de ligação força `true`)
  (`ui/common/Components.kt`, `ui/incall/InCallActivity.kt`, `ui/dialer/DialerScreen.kt`).
- **Teste de regressão:** `test/.../regression/Bug007ContrasteSeloRotaTest.kt` (JVM; mede o
  contraste nos fundos claro, escuro e da tela de ligação).
- **Status:** corrigido em 07/12/2026.

## BUG-008 — Atraso ao digitar no teclado e ao buscar na agenda
- **Onde:** aba Teclado (sugestões e nome do contato enquanto digita) e busca da aba Contatos.
  Relatado pelo usuário no uso real, com a agenda completa.
- **Sintoma:** cada dígito demorava a aparecer; a busca da agenda também "engasgava".
- **Causa:** a cada tecla, a agenda INTEIRA era percorrida na thread da tela, refazendo para cada
  contato remoção de acentos, separação do nome em palavras por expressão regular, conversão T9 e
  comparação de todos os números (também para achar o nome do número digitado). Quanto maior a
  agenda, maior o travamento.
- **Correção:** `data/ContactSearchIndex.kt` pré-calcula tudo uma vez por carga da agenda (fora da
  thread da tela, em `ContactsRepository.refresh`); o teclado e a busca usam o índice via
  `produceState` + `Dispatchers.Default` — uma tecla nova cancela a busca anterior e a tela não
  espera. Nome do número digitado: mapa pelos últimos 8 dígitos (consulta direta).
- **Teste de regressão:** `test/.../regression/Bug008BuscaLentaTest.kt` (JVM): mesmo resultado da
  regra antiga e ≥ 5× mais rápido por tecla em agenda de 5.000 contatos. Conferido que falha ao
  reintroduzir o cálculo por tecla (antigo 89 ms × 63 ms).
- **Status:** corrigido em 07/12/2026.

## BUG-009 — Atualização "esquecida" depois de liberar a instalação
- **Onde:** Ajustes → Atualizações, na primeira atualização pelo app (encontrado no teste da
  0.1.9 → 0.2.0 no Moto G10).
- **Sintoma:** o app baixava a versão nova e abria "Instalar apps desconhecidos"; depois de liberar
  e voltar, a tela mostrava de novo "Buscar atualizações" e o instalador não abria.
- **Causa:** ao mudar essa permissão o Android mata o processo do app ("REQUEST_INSTALL_PACKAGES
  changed"). O estado "pronto para instalar" só existia na memória e se perdia; o APK continuava
  no cache, mas ninguém o reencontrava. (A limpeza antiga também deixava `.apk.part` de downloads
  interrompidos para trás.)
- **Correção:** `Updater.restore()` (chamado ao abrir o app, em segundo plano) apaga arquivos
  velhos/incompletos e, havendo APK mais novo já baixado, confere de novo e volta ao estado
  "Instalar versão X". Ao mandar o usuário para a permissão, uma marca é salva; na volta o
  instalador abre sozinho uma vez. Regras de arquivos em `UpdateFiles` (`update/AppVersion.kt`).
- **Teste de regressão:** `test/.../regression/Bug009AtualizacaoPerdidaTest.kt` (JVM) + teste
  manual no aparelho (liberar a permissão pela primeira vez e conferir que o instalador abre).
  Conferido no Moto G10 na atualização 0.2.0 → 0.2.1: processo morto e reiniciado, instalador
  abriu sozinho.
- **Status:** corrigido em 07/12/2026 (versão 0.2.1).

## BUG-010 — Chamada recebida em tela cheia, mas sem som
- **Onde:** chamadas recebidas (SIP e, com o app como discador padrão, também do chip). Relatado
  pelo usuário na 0.2.1.
- **Sintoma:** a tela da chamada aparecia, mas o celular não tocava.
- **Causa:** ninguém tocava. A conta SIP é "self-managed" (o Android não toca por ela) e o "toque
  nativo" do Linphone não toca com essa integração; como discador padrão, o manifesto declara
  `IN_CALL_SERVICE_RINGING`, ou seja, o próprio app deveria tocar. O canal da notificação estava
  sem som contando com isso.
- **Correção:** `telecom/Ringer.kt` toca o toque do aparelho em repetição (e vibra) enquanto houver
  chamada recebida, e para ao atender, recusar ou desligar. A regra `RingPolicy` respeita modo
  silencioso/vibrar, a opção "vibrar ao tocar" e o "Não perturbe" (ninguém / contatos / favoritos /
  todos). Em outra ligação, só um bipe de espera. Toque do Linphone desligado para não tocar em
  dobro.
- **Teste de regressão:** `test/.../regression/Bug010ChamadaSemSomTest.kt` (JVM) + teste no
  aparelho com chamada SIP real.
- **Status:** corrigido em 07/12/2026.

## BUG-011 — Toque baixo, saindo pelo alto-falante de ouvido
- **Onde:** chamada recebida, depois da correção do BUG-010. Relatado no Galaxy S20 (alto-falante
  estéreo: o de ouvido também funciona como alto-falante).
- **Sintoma:** o celular tocava, mas baixo, pelo alto-falante de chamada e não pelo de
  música/notificações.
- **Causa provável:** durante a chamada recebida o Android põe o áudio em modo de telefonia
  (`MODE_RINGTONE`, pedido pelo Telecom) e, nesse modo, alguns aparelhos mandam o toque para o
  alto-falante de ouvido.
- **Correção:** o `Ringer` toca com `MediaPlayer` e pede explicitamente o alto-falante
  (`setPreferredDevice(TYPE_BUILTIN_SPEAKER)`), exceto com fone com fio/USB/Bluetooth conectado.
  Registros de diagnóstico (modo de áudio, alto-falante forçado, toque do Linphone desligado).
- **Teste de regressão:** depende do roteamento de áudio do aparelho (sem teste JVM possível):
  teste manual com chamada SIP real no S20 — o toque deve sair alto pelo alto-falante de baixo.
- **Status:** corrigido em 07/12/2026 (0.2.2), aguardando confirmação no S20.

## BUG-012 — Chamada SIP com o app fora da tela tocava também no falante de orelha
- **Onde:** chamada SIP recebida com o app em segundo plano/fechado (relatado no S20, 0.2.3).
- **Sintoma:** o toque começava no alto-falante, mas o falante de orelha tocava junto ("como era
  antes"); o aparelho passava a priorizar o de orelha e o toque ficava baixo.
- **Causa:** o toque do próprio Linphone continuava ligado. A correção do BUG-010 usava
  `ring = null`, que não desliga o toque — o Linphone volta ao toque padrão dele, tocado pelo áudio
  de chamada (falante de orelha), o que também puxa o roteamento do aparelho para esse falante.
- **Correção:** `sip/LinphoneRinging.kt`: `disableCallRinging(true)`, toque nativo e toque com
  early media desligados ao criar o motor; a cada chamada recebida, confere de novo e chama
  `stopRinging()`. Só o `Ringer` do app toca, pelo alto-falante.
- **Teste de regressão:** `test/.../regression/Bug012ToqueDobradoOrelhaTest.kt` (JVM, com um
  `Core` falso). Conferido que falha com a configuração antiga (`ring = null`) e passa com a nova.
  Falta confirmar no S20 com chamada real.
- **Status:** corrigido em 11/12/2026.
