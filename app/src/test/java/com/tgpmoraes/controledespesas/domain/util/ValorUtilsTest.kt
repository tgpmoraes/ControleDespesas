package com.tgpmoraes.controledespesas.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ValorUtilsTest {

    private fun valido(texto: String, esperado: Double) =
        assertEquals("'$texto'", esperado, ValorUtils.lerValor(texto)!!, 0.0)

    private fun invalido(texto: String) =
        assertNull("'$texto' deveria ser inválido", ValorUtils.lerValor(texto))

    @Test
    fun aceitaFormatosValidos() {
        valido("10,50", 10.50)
        valido("10.50", 10.50)
        valido("1.234,56", 1234.56)
        valido("1234,56", 1234.56)
        valido("1.234", 1234.0)
        valido("1.234.567,89", 1234567.89)
        valido("10", 10.0)
        valido("10,5", 10.5)
        valido("10.5", 10.5)
        valido("0,01", 0.01)
        valido(" 25,00 ", 25.0)
        valido("R$ 7,90", 7.9)
    }

    @Test
    fun recusaInvalidosVaziosEZero() {
        invalido("")
        invalido("   ")
        invalido("abc")
        invalido("0")
        invalido("0,00")
        invalido("-5,00")
        invalido("10,")
        invalido("10,505")
        invalido("1,234,56")
        invalido("12.34.56")
        invalido("1.23,45")
        invalido("12.3456")
        invalido("1 234")
    }

    @Test
    fun formataNoPadraoBrasileiro() {
        assertEquals("1.234,50", ValorUtils.formatarValor(1234.5))
        assertEquals("10,00", ValorUtils.formatarValor(10.0))
        assertEquals("R$ 0,99", ValorUtils.formatarMoeda(0.99))
    }

    @Test
    fun valorFormatadoPodeSerLidoDeVolta() {
        for (v in listOf(0.01, 10.5, 1234.56, 999999.99)) {
            assertEquals(v, ValorUtils.lerValor(ValorUtils.formatarValor(v))!!, 0.0)
        }
    }
}
