package com.fortlink.callrouter

import com.fortlink.callrouter.routing.NetworkSnapshot
import com.fortlink.callrouter.routing.Quality
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.routing.RouteDecider
import com.fortlink.callrouter.routing.RoutingMode
import com.fortlink.callrouter.routing.RoutingPrefs
import com.fortlink.callrouter.routing.SipBearer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteDeciderTest {

    private val goodWifiSip = NetworkSnapshot(
        wifiConnected = true, wifiValidated = true, wifiRssi = -55,
        sipConfigured = true, sipRegistered = true,
    )
    private val auto = RoutingPrefs()

    @Test fun `chip bom vai pelo chip mesmo com wifi otimo`() {
        val d = RouteDecider.decide(goodWifiSip.copy(cellInService = true, cellLevel = 2), auto)
        assertEquals(Route.CHIP, d.route)
    }

    @Test fun `chip fraco e wifi melhor vai pelo SIP`() {
        val d = RouteDecider.decide(goodWifiSip.copy(cellInService = true, cellLevel = 1), auto)
        assertEquals(Route.SIP, d.route)
        assertEquals(SipBearer.WIFI, d.sipBearer)
    }

    @Test fun `chip fraco e wifi pior continua no chip`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 1, wifiRssi = -88)
        assertEquals(Route.CHIP, RouteDecider.decide(s, auto).route)
    }

    @Test fun `sem servico no chip usa SIP`() {
        val d = RouteDecider.decide(goodWifiSip.copy(cellInService = false, cellLevel = 0), auto)
        assertEquals(Route.SIP, d.route)
    }

    @Test fun `wifi sem internet validada nao serve para SIP`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 1, wifiValidated = false)
        assertEquals(Route.CHIP, RouteDecider.decide(s, auto).route)
    }

    @Test fun `SIP nao registrado no wifi nao e usado`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 1, sipRegistered = false)
        assertEquals(Route.CHIP, RouteDecider.decide(s, auto).route)
    }

    @Test fun `senha SIP recusada desativa SIP`() {
        val s = goodWifiSip.copy(cellInService = false, sipAuthFailed = true)
        val d = RouteDecider.decide(s, auto)
        assertEquals(Route.CHIP, d.route)
        assertEquals(0, d.sipQuality)
    }

    @Test fun `dados moveis so com a opcao ligada`() {
        val s = NetworkSnapshot(
            cellInService = false, cellLevel = 3, mobileDataConnected = true,
            mobileDataValidated = true, sipConfigured = true,
        )
        assertEquals(Route.CHIP, RouteDecider.decide(s, auto).route)
        val d = RouteDecider.decide(s, auto.copy(allowSipOnMobileData = true))
        assertEquals(Route.SIP, d.route)
        assertEquals(SipBearer.MOBILE_DATA, d.sipBearer)
    }

    @Test fun `emergencia sempre pelo chip`() {
        val s = goodWifiSip.copy(cellInService = false)
        val d = RouteDecider.decide(s, auto.copy(mode = RoutingMode.PREFER_SIP), forced = Route.SIP, emergency = true)
        assertEquals(Route.CHIP, d.route)
    }

    @Test fun `escolha manual e respeitada`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 4)
        val d = RouteDecider.decide(s, auto, forced = Route.SIP)
        assertEquals(Route.SIP, d.route)
        assertTrue(d.forced)
    }

    @Test fun `prioridade SIP usa SIP com chip otimo`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 4)
        assertEquals(Route.SIP, RouteDecider.decide(s, auto.copy(mode = RoutingMode.PREFER_SIP)).route)
    }

    @Test fun `prioridade SIP volta pro chip quando wifi ruim`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 3, wifiRssi = -86)
        assertEquals(Route.CHIP, RouteDecider.decide(s, auto.copy(mode = RoutingMode.PREFER_SIP)).route)
    }

    @Test fun `prioridade chip usa chip mesmo fraco`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 1)
        assertEquals(Route.CHIP, RouteDecider.decide(s, auto.copy(mode = RoutingMode.PREFER_CHIP)).route)
    }

    @Test fun `limite de barras configuravel`() {
        val s = goodWifiSip.copy(cellInService = true, cellLevel = 2)
        assertEquals(Route.SIP, RouteDecider.decide(s, auto.copy(minCellLevel = 3)).route)
    }

    @Test fun `qualidade do wifi por rssi`() {
        assertEquals(0, Quality.rssiToQuality(-95))
        assertEquals(50, Quality.rssiToQuality(-70))
        assertEquals(100, Quality.rssiToQuality(-40))
    }

    @Test fun `sem rede nenhuma tenta chip`() {
        val d = RouteDecider.decide(NetworkSnapshot(), auto)
        assertEquals(Route.CHIP, d.route)
        assertNull(d.sipBearer)
    }
}
