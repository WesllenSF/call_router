package com.fortlink.callrouter

import com.fortlink.callrouter.routing.NetworkSnapshot
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.RouteDecider
import com.fortlink.callrouter.routing.RoutingPrefs
import com.fortlink.callrouter.routing.SipBearer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ramais do PABX (número com exatamente N dígitos) saem pelo SIP. */
class ExtensionRoutingTest {

    private val prefs = RoutingPrefs(extensionEnabled = true, extensionDigits = 4)

    private val chipBom = NetworkSnapshot(cellInService = true, cellLevel = 4, sipConfigured = true)
    private val wifiBom = chipBom.copy(wifiConnected = true, wifiValidated = true, wifiRssi = -55, sipRegistered = true)
    private val wifiFraco = wifiBom.copy(wifiRssi = -86)
    private val soDados = chipBom.copy(mobileDataConnected = true, mobileDataValidated = true)

    @Test fun `ramal e so numero com exatamente N digitos`() {
        assertTrue(prefs.isExtension("2001"))
        assertTrue(prefs.isExtension("20-01"))
        assertFalse(prefs.isExtension("201"))
        assertFalse(prefs.isExtension("20011"))
        assertFalse(prefs.isExtension("*144"))
        assertFalse(prefs.isExtension("#123"))
        assertFalse(prefs.copy(extensionEnabled = false).isExtension("2001"))
        assertFalse(prefs.copy(extensionDigits = 1).isExtension("2"))
    }

    @Test fun `wifi bom liga direto pelo SIP sem perguntar, mesmo com chip bom`() {
        val d = RouteDecider.decide(wifiBom, prefs, extension = true)
        assertEquals(Route.SIP, d.route)
        assertEquals(SipBearer.WIFI, d.sipBearer)
        assertFalse(d.confirmMobileData)
        assertNull(d.blockedReason)
    }

    @Test fun `sem wifi e com dados moveis pergunta antes`() {
        val d = RouteDecider.decide(soDados, prefs, extension = true)
        assertEquals(Route.SIP, d.route)
        assertEquals(SipBearer.MOBILE_DATA, d.sipBearer)
        assertTrue(d.confirmMobileData)
    }

    @Test fun `wifi fraco e dados melhores pergunta, mesmo com SIP pelos dados desligado`() {
        val d = RouteDecider.decide(wifiFraco.copy(mobileDataConnected = true, mobileDataValidated = true), prefs, extension = true)
        assertTrue(d.confirmMobileData)
        assertFalse(prefs.allowSipOnMobileData)
    }

    @Test fun `wifi fraco sem dados vai pelo wifi mesmo`() {
        val d = RouteDecider.decide(wifiFraco, prefs, extension = true)
        assertEquals(SipBearer.WIFI, d.sipBearer)
        assertFalse(d.confirmMobileData)
    }

    @Test fun `sem rede ou sem conta SIP nao liga`() {
        assertNotNull(RouteDecider.decide(chipBom, prefs, extension = true).blockedReason)
        assertNotNull(RouteDecider.decide(wifiBom.copy(sipConfigured = false), prefs, extension = true).blockedReason)
        assertNotNull(RouteDecider.decide(wifiBom.copy(sipAuthFailed = true), prefs, extension = true).blockedReason)
    }

    @Test fun `emergencia e rota forcada continuam valendo`() {
        assertEquals(Route.CHIP, RouteDecider.decide(wifiBom, prefs, emergency = true, extension = true).route)
        val forcado = RouteDecider.decide(wifiBom, prefs, forced = Route.CHIP, extension = true)
        assertEquals(Route.CHIP, forcado.route)
        assertTrue(forcado.forced)
    }

    @Test fun `sem escolha do usuario os ramais acompanham a conta SIP com 3 digitos`() {
        val padrao = RoutingPrefs()
        assertEquals(3, padrao.extensionDigits)
        val semConta = padrao.withExtensionDefaults(sipReady = false)
        assertFalse(semConta.extensionEnabled)
        val comConta = padrao.withExtensionDefaults(sipReady = true)
        assertTrue(comConta.extensionEnabled)
        assertEquals(3, comConta.extensionDigits)
        assertTrue(comConta.isExtension("201"))
        assertFalse(comConta.isExtension("2001"))
    }

    @Test fun `quem ja usava 4 digitos sem ter mexido passa para o padrao`() {
        val antigo = RoutingPrefs(extensionEnabled = false, extensionDigits = 4)
        val novo = antigo.withExtensionDefaults(sipReady = true)
        assertTrue(novo.extensionEnabled)
        assertEquals(3, novo.extensionDigits)
    }

    @Test fun `escolha do usuario e respeitada`() {
        val desligou = RoutingPrefs(extensionEnabled = false, extensionUserSet = true)
        assertFalse(desligou.withExtensionDefaults(sipReady = true).extensionEnabled)
        val quatro = RoutingPrefs(extensionEnabled = true, extensionDigits = 4, extensionUserSet = true)
        assertEquals(4, quatro.withExtensionDefaults(sipReady = true).extensionDigits)
    }
}
