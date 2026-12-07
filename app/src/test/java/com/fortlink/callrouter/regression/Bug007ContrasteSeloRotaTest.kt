package com.fortlink.callrouter.regression

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.fortlink.callrouter.routing.Route
import com.fortlink.callrouter.ui.common.badgeColors
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-007: o selo "SIP"/"Chip" tinha contraste baixo — azul escuro sobre o verde escuro da tela
 * de ligação, e laranja sobre o fundo claro dos Recentes. Mínimo para texto legível: 4,5:1.
 */
class Bug007ContrasteSeloRotaTest {

    private fun contraste(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private val fundosEscuros = listOf(Color(0xFF111614), Color(0xFF0B3D33)) // tema escuro, tela de ligação
    private val fundosClaros = listOf(Color(0xFFF8FAF9))

    @Test fun `selo legivel em todos os fundos`() {
        for (route in Route.entries) {
            for ((escuro, fundos) in listOf(true to fundosEscuros, false to fundosClaros)) {
                val (fg, bg) = badgeColors(route, onDark = escuro)
                for (fundo in fundos) {
                    val c = contraste(fg, bg.compositeOver(fundo))
                    assertTrue("$route escuro=$escuro fundo=$fundo: contraste %.2f".format(c), c >= 4.5)
                }
            }
        }
    }
}
