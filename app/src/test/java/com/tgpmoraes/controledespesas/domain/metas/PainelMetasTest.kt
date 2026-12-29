package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.tgpmoraes.controledespesas.domain.util.MesRef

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
        ) { Disponivel(it.metaMensal) }

        val l = metas.single { it.classificacaoId == "l" }
        assertEquals(0.0, l.totalGasto, 0.0)
        assertEquals(200.0, l.saldoDisponivel, 0.0)
        assertFalse(l.estourado)
        assertEquals(2, metas.size)
    }

    @Test
    fun semClassificacaoSoQuandoHouverDespesa() {
        val semNada = PainelMetas.montarMetas(listOf(mercado), emptyList()) { Disponivel(it.metaMensal) }
        assertTrue(semNada.none { it.classificacaoNome == PainelMetas.SEM_CLASSIFICACAO })

        val metas = PainelMetas.montarMetas(
            listOf(mercado),
            listOf(
                despesa(null, 10.0),
                despesa("removida", 15.0),
                despesa("m", 20.0)
            )
        ) { Disponivel(it.metaMensal) }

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
        ) { Disponivel(it.metaMensal) }

        assertEquals(
            listOf("Mercado", "Educação", "Lazer"),
            metas.map { it.classificacaoNome }
        )
    }

    @Test
    fun usaODisponivelInformado() {
        val metas = PainelMetas.montarMetas(listOf(mercado), emptyList()) { Disponivel(-50.0) }
        assertEquals(-50.0, metas.single().saldoDisponivel, 0.0)
        assertTrue(metas.single().estourado)
    }

    // --- Escolha do disponível (dez/2026 como mês atual) ---

    private fun tipo(ano: Int, mes: Int) = PainelMetas.tipoMes(ano, mes, 2026, 12)

    @Test
    fun tipoDoMesConsideraAViradaDeAno() {
        assertEquals(TipoMes.ATUAL, tipo(2026, 12))
        assertEquals(TipoMes.PASSADO, tipo(2026, 11))
        assertEquals(TipoMes.PASSADO, tipo(2025, 12))
        assertEquals(TipoMes.FUTURO, tipo(2027, 1))
    }

    @Test
    fun mesAtualUsaContaCorrente() {
        val d = PainelMetas.escolherDisponivel(TipoMes.ATUAL, mercado, 812.5, 999.0)
        assertEquals(Disponivel(812.5), d)
    }

    @Test
    fun mesAtualSemContaCorrenteUsaMeta() {
        val d = PainelMetas.escolherDisponivel(TipoMes.ATUAL, mercado, null, null)
        assertEquals(Disponivel(500.0), d)
    }

    @Test
    fun mesPassadoComRegistroUsaSaldoInicial() {
        val d = PainelMetas.escolherDisponivel(TipoMes.PASSADO, mercado, 812.5, -30.0)
        assertEquals(Disponivel(-30.0), d)
    }

    @Test
    fun mesPassadoSemRegistroUsaMetaComAviso() {
        val d = PainelMetas.escolherDisponivel(TipoMes.PASSADO, mercado, 812.5, null)
        assertEquals(Disponivel(500.0, PainelMetas.AVISO_SEM_HISTORICO), d)
    }

    @Test
    fun mesFuturoUsaMetaComoPrevisto() {
        val d = PainelMetas.escolherDisponivel(TipoMes.FUTURO, mercado, 812.5, 100.0)
        assertEquals(Disponivel(500.0, PainelMetas.AVISO_PREVISTO), d)
    }

    @Test
    fun avisoChegaAoResumo() {
        val metas = PainelMetas.montarMetas(listOf(mercado), emptyList()) {
            PainelMetas.escolherDisponivel(TipoMes.FUTURO, it, null, null)
        }
        assertEquals(PainelMetas.AVISO_PREVISTO, metas.single().avisoSaldo)
    }

    // --- Meta vigente e crédito das receitas ---

    private val tributos = Classificacao(
        id = "t", nome = "Tributos", metaMensal = 100.0,
        ajustesMeta = listOf(com.tgpmoraes.controledespesas.data.model.AjusteMeta("2027-01", 150.0))
    )

    @Test
    fun mesAtualSomaOCreditoDasReceitas() {
        val d = PainelMetas.escolherDisponivel(
            TipoMes.ATUAL, tributos, 320.0, null, MesRef(2026, 12), 1250.35
        )
        assertEquals(Disponivel(1570.35), d)
    }

    @Test
    fun mesPassadoSomaOCreditoDoRegistro() {
        val d = PainelMetas.escolherDisponivel(
            TipoMes.PASSADO, tributos, null, 200.0, MesRef(2026, 11), 40.0
        )
        assertEquals(Disponivel(240.0), d)
    }

    @Test
    fun mesFuturoUsaAMetaVigente() {
        val d = PainelMetas.escolherDisponivel(TipoMes.FUTURO, tributos, null, null, MesRef(2027, 2))
        assertEquals(Disponivel(150.0, PainelMetas.AVISO_PREVISTO), d)
    }

    @Test
    fun resumoMostraAMetaVigenteDoMes() {
        val metas = PainelMetas.montarMetas(listOf(tributos), emptyList(), MesRef(2027, 1)) {
            Disponivel(0.0)
        }
        assertEquals(150.0, metas.single().metaMensal, 0.0)
    }
}
