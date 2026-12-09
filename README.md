# Roteador de Chamadas

## 📲 [Baixar o app (APK, versão mais recente)](https://github.com/WesllenSF/call_router/releases/latest/download/RoteadorChamadas.apk)

Abra este link **no celular Android**: o download começa direto e sempre traz a versão mais nova.

1. Toque no arquivo baixado (`RoteadorChamadas.apk`) e em **Instalar**.
2. Se o Android pedir, libere **"Instalar apps desconhecidos"** para o navegador e volte.
3. Se aparecer o **Google Play Protect**, toque em **Mais detalhes → Instalar sem análise**
   (o app não vem da Play Store, por isso o aviso).

Depois de instalado, as próximas versões chegam pelo próprio app: **Ajustes → Atualizações →
Buscar atualizações**. Notas de cada versão: [Releases](https://github.com/WesllenSF/call_router/releases).

---

Discador Android que escolhe sozinho por onde a ligação sai:

- **Chip** quando o sinal da operadora está minimamente bom (padrão: 2 de 4 barras);
- **SIP** (conta do PABX) quando o chip está fraco e o Wi-Fi está melhor;
- a prioridade pode ser trocada na hora (Automático / Chip / SIP) no topo do teclado, e cada
  ligação pode ser forçada por uma rota (botão ⇄ ao lado do botão de ligar);
- **ramais do PABX** (opcional, Ajustes → Roteamento): números com a quantidade de dígitos
  configurada saem sempre pela conta SIP — direto com Wi-Fi bom; sem Wi-Fi bom, o app pergunta
  antes se pode usar os dados móveis;
- números de emergência (190, 192, 193…) **sempre** saem pelo chip.

Também funciona como **discador padrão** (opcional): recebe e mostra as ligações do chip, lista
contatos do aparelho, salva contatos novos e mostra o histórico (com selo Chip/SIP).

## Primeira abertura

Pelo computador, com depuração USB: `adb install -r .\RoteadorChamadas-<versão>.apk` (o APK gerado
fica na raiz do projeto e não vai para o git).

Na primeira abertura: conceder as permissões e, se quiser, "Usar como discador padrão".
Depois, em **Ajustes → Conta SIP**: ramal, senha, servidor do PABX, porta e transporte.

## Economia de bateria

- O registro SIP só fica ativo **com Wi-Fi conectado**; sem Wi-Fi o motor SIP é desligado.
- Nenhuma consulta periódica em segundo plano: o sinal só é lido com a tela aberta (a cada 3 s)
  e na hora de ligar; o Wi-Fi é acompanhado por aviso do próprio Android.
- Se o PABX não responder, novas tentativas com espera crescente (30 s → 5 min).
- "SIP pelos dados móveis" é opcional (Ajustes → Roteamento), desligado por padrão: quando ligado,
  o motor SIP só é ligado durante a ligação.
- Para receber chamadas SIP com a tela desligada, use Ajustes → Aparelho → "Liberar".

## Desenvolvimento

- Kotlin + Jetpack Compose, minSdk 29 (Android 10), Linphone SDK 5.5 (sem vídeo).
- Compilar: `$env:JAVA_HOME="C:\Program Files\Java\jdk-17"; .\gradlew.bat assembleRelease`
- Testes: `.\scripts\testes.ps1` (JVM) ou `.\scripts\testes.ps1 -Aparelho` (inclui testes de
  interface no celular, sem desinstalar o app).
- Bugs encontrados, causas, correções e testes de regressão: [docs/BUGS.md](docs/BUGS.md).

| Pasta | O quê |
|---|---|
| `routing/` | Regra de escolha chip × SIP (Kotlin puro, testada) |
| `monitor/` | Leitura de sinal do chip, Wi-Fi e dados móveis |
| `sip/` | Linphone, conta "self-managed" no Telecom, novas tentativas de registro |
| `telecom/` | Ligações do chip (discador padrão), notificações, início da ligação |
| `service/` | Serviço leve que liga/desliga o SIP conforme o Wi-Fi |
| `ui/` | Teclado, Recentes, Contatos, Ajustes, tela de ligação |

## Licença

Código aberto sob a **GNU GPL v3** (arquivo [LICENSE](LICENSE)) — a mesma licença do Linphone SDK,
usado como motor SIP. Quem distribuir versões modificadas precisa publicar o código também sob GPLv3.

## Atualizações

Ajustes → Atualizações → **Buscar atualizações**: o app procura a última Release em
<https://github.com/WesllenSF/call_router/releases>, baixa o `RoteadorChamadas.apk`, confere que é
deste app e assinado com a mesma chave, e abre o instalador do Android.

Publicar uma versão: `.\scripts\publicar.ps1 -Versao 0.2.1 -Notas "o que mudou"` (precisa do
`gh` logado e do `keystore.properties` com a chave de assinatura, que fica fora do git).
