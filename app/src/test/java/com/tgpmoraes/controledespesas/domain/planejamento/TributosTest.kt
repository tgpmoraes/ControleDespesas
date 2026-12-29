package com.tgpmoraes.controledespesas.domain.planejamento

import com.tgpmoraes.controledespesas.domain.util.MesRef
import com.tgpmoraes.controledespesas.domain.util.ValorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TributosTest {

    @Test
    fun arredondaEmCentavosMeioParaCima() {
        // 1.234,57 x 15% = 185,1855 -> 185,19
        assertEquals(SeparacaoTributos(185.19, 1049.38), Tributos.separar(1234.57, 15.0))
        // 0,10 x 5% = 0,005 -> 0,01 (meio para cima, sem erro de ponto flutuante)
        assertEquals(SeparacaoTributos(0.01, 0.09), Tributos.separar(0.10, 5.0))
        // 1.000,00 x 16,33% = 163,30
        assertEquals(SeparacaoTributos(163.3, 836.7), Tributos.separar(1000.0, 16.33))
    }

    @Test
    fun semTributos() {
        assertEquals(SeparacaoTributos(0.0, 2500.0), Tributos.separar(2500.0, 0.0))
    }

    @Test
    fun tudoTributo() {
        assertEquals(SeparacaoTributos(99.99, 0.0), Tributos.separar(99.99, 100.0))
    }

    @Test
    fun leituraDePercentual() {
        assertEquals(15.0, ValorUtils.lerPercentual("15")!!, 0.0)
        assertEquals(15.5, ValorUtils.lerPercentual("15,5")!!, 0.0)
        assertEquals(6.0, ValorUtils.lerPercentual("6%")!!, 0.0)
        assertEquals(0.0, ValorUtils.lerPercentual("0")!!, 0.0)
        assertNull(ValorUtils.lerPercentual("101"))
        assertNull(ValorUtils.lerPercentual("-1"))
        assertNull(ValorUtils.lerPercentual("abc"))
        assertEquals("15,5", ValorUtils.formatarPercentual(15.5))
        assertEquals("15", ValorUtils.formatarPercentual(15.0))
    }

    @Test
    fun valorOuZero() {
        assertEquals(0.0, ValorUtils.lerValorOuZero("0,00")!!, 0.0)
        assertEquals(0.0, ValorUtils.lerValorOuZero("0")!!, 0.0)
        assertEquals(1234.5, ValorUtils.lerValorOuZero("1.234,50")!!, 0.0)
        assertNull(ValorUtils.lerValorOuZero("x"))
    }

    @Test
    fun mesDigitado() {
        assertEquals(MesRef(2027, 1), MesRef.lerDigitado("01/2027"))
        assertEquals(MesRef(2027, 1), MesRef.lerDigitado("1/2027"))
        assertEquals(MesRef(2027, 1), MesRef.lerDigitado("2027-01"))
        assertNull(MesRef.lerDigitado("13/2027"))
        assertNull(MesRef.lerDigitado("2027"))
    }
}
