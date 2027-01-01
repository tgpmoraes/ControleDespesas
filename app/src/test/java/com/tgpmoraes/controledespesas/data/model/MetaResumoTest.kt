package com.tgpmoraes.controledespesas.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaResumoTest {

    private fun meta(saldo: Double, gasto: Double) = MetaResumo(
        classificacaoNome = "Mercado",
        metaMensal = 500.0,
        totalGasto = gasto,
        saldoDisponivel = saldo
    )

    @Test
    fun aReceberDoRessarcivel() {
        // Saldo -250 (não ressarcido no mês anterior) e 100 gastos no mês.
        assertEquals(350.0, meta(saldo = -250.0, gasto = 100.0).aReceber, 0.0)
        // Ressarcido por completo: nada a receber.
        assertEquals(0.0, meta(saldo = 300.0, gasto = 300.0).aReceber, 0.0)
        // Recebido a mais: também nada a receber.
        assertEquals(0.0, meta(saldo = 400.0, gasto = 300.0).aReceber, 0.0)
    }

    @Test
    fun saldoPositivoSemGasto() {
        val m = meta(saldo = 500.0, gasto = 0.0)
        assertEquals(500.0, m.restante, 0.0)
        assertFalse(m.estourado)
        assertEquals(0.0, m.percentual!!, 0.0)
        assertEquals(0f, m.progresso)
    }

    @Test
    fun saldoPositivoComGastoDentroDoLimite() {
        val m = meta(saldo = 500.0, gasto = 125.0)
        assertEquals(375.0, m.restante, 0.0)
        assertFalse(m.estourado)
        assertEquals(0.25, m.percentual!!, 1e-9)
        assertEquals(0.25f, m.progresso)
    }

    @Test
    fun saldoPositivoGastoIgualAoDisponivelNaoEstoura() {
        val m = meta(saldo = 0.3, gasto = 0.1 + 0.2) // 0.30000000000000004
        assertEquals(0.0, m.restante, 0.0)
        assertFalse(m.estourado)
    }

    @Test
    fun saldoPositivoEstourado() {
        val m = meta(saldo = 100.0, gasto = 150.0)
        assertEquals(-50.0, m.restante, 0.0)
        assertTrue(m.estourado)
        assertEquals(1.5, m.percentual!!, 1e-9)
        assertEquals(1f, m.progresso)
    }

    @Test
    fun saldoZeroSemGastoENeutro() {
        val m = meta(saldo = 0.0, gasto = 0.0)
        assertEquals(0.0, m.restante, 0.0)
        assertFalse(m.estourado)
        assertNull(m.percentual)
        assertEquals(0f, m.progresso)
    }

    @Test
    fun saldoZeroComGastoEstouraSemPercentual() {
        val m = meta(saldo = 0.0, gasto = 10.0)
        assertTrue(m.estourado)
        assertEquals(-10.0, m.restante, 0.0)
        assertNull(m.percentual)
        assertEquals(1f, m.progresso)
    }

    @Test
    fun saldoNegativoSemGastoJaEstaEstourado() {
        val m = meta(saldo = -80.0, gasto = 0.0)
        assertTrue(m.estourado)
        assertEquals(-80.0, m.restante, 0.0)
        assertNull(m.percentual)
        assertEquals(1f, m.progresso)
    }

    @Test
    fun saldoNegativoComGasto() {
        val m = meta(saldo = -80.0, gasto = 20.0)
        assertTrue(m.estourado)
        assertEquals(-100.0, m.restante, 0.0)
        assertNull(m.percentual)
    }
}
