# Registro de bugs

Todo bug encontrado recebe um número (BUG-NNN) e é registrado aqui com: onde apareceu,
sintoma, causa e correção. Cada bug tem um **teste de regressão** em
`app/src/test/java/com/fortlink/callrouter/regression/` (`Bug<NNN>...Test.kt`) que falha se o
bug voltar. Quando o bug só aparece no aparelho, o item traz também o roteiro de verificação manual.

Rodar todos os testes (unitários + regressão):

```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-17"; .\gradlew.bat testDebugUnitTest
```

Ou simplesmente `.\scripts\testes.ps1`.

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
