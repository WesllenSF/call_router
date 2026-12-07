package com.fortlink.callrouter

import com.fortlink.callrouter.update.AppVersion
import com.fortlink.callrouter.update.GithubReleases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {

    @Test fun `le versoes com e sem v`() {
        assertEquals(AppVersion(0, 2, 0), AppVersion.parse("v0.2.0"))
        assertEquals(AppVersion(1, 10, 3), AppVersion.parse("1.10.3"))
        assertEquals(AppVersion(2, 0, 0), AppVersion.parse("V2.0"))
        assertNull(AppVersion.parse("beta"))
        assertNull(AppVersion.parse("v1.2.3-rc1"))
    }

    @Test fun `compara numericamente e nao como texto`() {
        assertTrue(AppVersion.parse("0.10.0")!! > AppVersion.parse("0.9.9")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("0.99.99")!!)
        assertTrue(AppVersion.parse("0.2.0")!! > AppVersion.parse("0.1.0")!!)
        assertEquals(0, AppVersion.parse("v0.2.0")!!.compareTo(AppVersion.parse("0.2")!!))
    }

    @Test fun `tag a partir do redirecionamento do github`() {
        assertEquals("v0.2.0", GithubReleases.tagFromLocation("https://github.com/WesllenSF/call_router/releases/tag/v0.2.0"))
        assertEquals("v1.0.0", GithubReleases.tagFromLocation("https://github.com/x/y/releases/tag/v1.0.0/"))
        // Sem nenhuma release o GitHub manda para a lista de releases (sem /tag/)
        assertNull(GithubReleases.tagFromLocation("https://github.com/WesllenSF/call_router/releases"))
        assertNull(GithubReleases.tagFromLocation(null))
    }

    @Test fun `endereco do apk`() {
        assertEquals(
            "https://github.com/WesllenSF/call_router/releases/download/v0.2.0/RoteadorChamadas.apk",
            GithubReleases.downloadUrl("v0.2.0"),
        )
    }
}
