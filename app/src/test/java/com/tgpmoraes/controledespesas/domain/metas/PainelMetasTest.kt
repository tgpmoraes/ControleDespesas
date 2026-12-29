package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PainelMetasTest {

    private val mercado = Classificacao(id = "m", nome = "Mercado", metaMensal = 500.0)
    private val lazer = Classificacao(id = "l", nome = "Lazer", metaMensal = 200.0)
    private val educacao = Classificacao(id = "e", nome = "Educação", metaMensal = 300.0)

    private fun despesa(classificacaoId: String?, valor: Double) =
        Despesa(classificacaoId = classificacaoId, valor = valor)

    @Test
    fun classificacaoSemGastoApareceComZero() {
        val metas = PainelMetas.montarMetas(
            listOf(mercado, lazer),
            listOf(despesa("m", 100.0))
        ) { it.metaMensal }

        val l = metas.single { it.classificacaoId == "l" }
        assertEquals(0.0, l.totalGasto, 0.0)
        assertEquals(200.0, l.saldoDisponivel, 0.0)
        assertFalse(l.estourado)
        assertEquals(2, metas.size)
    }

    @Test
    fun semClassificacaoSoQuandoHouverDespesa() {
        val semNada = PainelMetas.montarMetas(listOf(mercado), emptyList()) { it.metaMensal }
        assertTrue(semNada.none { it.classificacaoNome == PainelMetas.SEM_CLASSIFICACAO })

        val metas = PainelMetas.montarMetas(
            listOf(mercado),
            listOf(
                despesa(null, 10.0),
                despesa("removida", 15.0),
                despesa("m", 20.0)
            )
        ) { it.metaMensal }

        val sem = metas.single { it.classificacaoNome == PainelMetas.SEM_CLASSIFICACAO }
        assertNull(sem.classificacaoId)
        assertEquals(25.0, sem.totalGasto, 0.0)
        assertTrue(sem.estourado)
        assertEquals(20.0, metas.single { it.classificacaoId == "m" }.totalGasto, 0.0)
    }

    @Test
    fun estouradasPrimeiroDepoisPorNome() {
        val metas = PainelMetas.montarMetas(
            listOf(mercado, lazer, educacao),
            listOf(despesa("m", 600.0))
        ) { it.metaMensal }

        assertEquals(
            listOf("Mercado", "Educação", "Lazer"),
            metas.map { it.classificacaoNome }
        )
    }

    @Test
    fun usaODisponivelInformado() {
        val metas = PainelMetas.montarMetas(listOf(mercado), emptyList()) { -50.0 }
        assertEquals(-50.0, metas.single().saldoDisponivel, 0.0)
        assertTrue(metas.single().estourado)
    }
}
