package com.fortlink.callrouter.regression

import com.fortlink.callrouter.update.AppVersion
import com.fortlink.callrouter.update.UpdateFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-009: na primeira atualização, ao liberar "instalar apps desconhecidos" o Android mata o
 * processo do app. Ao voltar, o download já conferido era esquecido (tela voltava a "Buscar
 * atualizações") e o instalador não abria. A volta precisa reencontrar o APK pendente.
 */
class Bug009AtualizacaoPerdidaTest {

    private val instalada = AppVersion.parse("0.1.9")!!

    @Test fun `apk novo baixado antes do processo morrer e reencontrado`() {
        val pasta = listOf("RoteadorChamadas-0.2.0.apk")
        assertEquals("RoteadorChamadas-0.2.0.apk", UpdateFiles.pending(pasta, instalada))
        assertFalse(UpdateFiles.toDelete(pasta, instalada).contains("RoteadorChamadas-0.2.0.apk"))
    }

    @Test fun `nome do arquivo baixado e o mesmo que a volta procura`() {
        val v = AppVersion.parse("0.2.0")!!
        assertEquals(v, UpdateFiles.versionOf(UpdateFiles.fileName(v)))
    }

    @Test fun `download interrompido e versoes ja instaladas sao apagados e nao ficam pendentes`() {
        val pasta = listOf(
            "RoteadorChamadas-0.2.0.apk.part",
            "RoteadorChamadas-0.1.9.apk",
            "RoteadorChamadas-0.1.0.apk",
            "outro.tmp",
        )
        assertNull(UpdateFiles.pending(pasta, instalada))
        assertEquals(pasta.toSet(), UpdateFiles.toDelete(pasta, instalada).toSet())
    }

    @Test fun `com varios downloads fica o mais novo`() {
        val pasta = listOf("RoteadorChamadas-0.2.0.apk", "RoteadorChamadas-0.10.0.apk", "RoteadorChamadas-0.3.1.apk")
        assertEquals("RoteadorChamadas-0.10.0.apk", UpdateFiles.pending(pasta, instalada))
        assertTrue(UpdateFiles.toDelete(pasta, instalada).isEmpty())
    }
}
