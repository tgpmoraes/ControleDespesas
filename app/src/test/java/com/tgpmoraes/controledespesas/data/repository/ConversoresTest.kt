package com.tgpmoraes.controledespesas.data.repository

import com.tgpmoraes.controledespesas.data.model.AjusteMeta
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Documentos antigos, sem os campos novos, continuam sendo lidos. */
class ConversoresTest {

    @Test
    fun ressarcimentoIdaEVolta() {
        val dados = mapOf(
            "classificacaoId" to "lu", "descricao" to "Pix", "valor" to 543L,
            "data" to 1798783200000L, "criadoEm" to 1798790000000L
        )
        val r = Conversores.ressarcimento("r1", dados)
        assertEquals("r1", r.id)
        assertEquals("lu", r.classificacaoId)
        assertEquals(543.0, r.valor, 0.0)
        assertEquals(1798783200000L, r.data)
        assertEquals(dados.mapValues { (k, v) -> if (k == "valor") 543.0 else v }, Conversores.dadosRessarcimento(r))
    }

    @Test
    fun tipoRessarcivel() {
        val c = Conversores.classificacao("lu", mapOf("nome" to "Luzinete", "tipo" to "ressarcivel"))
        assertEquals(TipoClassificacao.RESSARCIVEL, c.tipo)
        assertEquals("ressarcivel", Conversores.dadosPlanejamentoClassificacao(c)["tipo"])
    }

    @Test
    fun classificacaoAntigaFicaADefinirSemAjustes() {
        val c = Conversores.classificacao("a", mapOf("nome" to "Mercado", "metaMensal" to 500L))
        assertEquals(500.0, c.metaMensal, 0.0)
        assertNull(c.tipo)
        assertEquals(TipoClassificacao.VARIAVEL, c.tipoEfetivo)
        assertTrue(c.ajustesMeta.isEmpty())
        assertNull(c.revisarEm)
    }

    @Test
    fun classificacaoComCamposNovos() {
        val c = Conversores.classificacao(
            "t", mapOf(
                "nome" to "Tributos",
                "metaMensal" to 100.0,
                "tipo" to "provisao",
                "ajustesMeta" to listOf(
                    mapOf("aPartirDe" to "2027-01", "valor" to 150L),
                    mapOf("aPartirDe" to "2027-02"),
                    "lixo"
                ),
                "revisarEm" to "2027-06"
            )
        )
        assertEquals(TipoClassificacao.PROVISAO, c.tipo)
        assertEquals(listOf(AjusteMeta("2027-01", 150.0)), c.ajustesMeta)
        assertEquals("2027-06", c.revisarEm)
    }

    @Test
    fun tipoDesconhecidoFicaADefinir() {
        assertNull(Conversores.classificacao("a", mapOf("tipo" to "outro")).tipo)
    }

    @Test
    fun registroAntigoSemCreditoReceitasValeZero() {
        val r = Conversores.registro(
            mapOf(
                "classificacaoId" to "a", "ano" to 2026L, "mes" to 11L,
                "saldoInicial" to 500.0, "gasto" to 200.0,
                "metaCreditada" to 500.0, "saldoFinal" to 800.0
            )
        )!!
        assertEquals(0.0, r.creditoReceitas, 0.0)
        assertEquals(500.0, r.saldoInicial, 0.0)
    }

    @Test
    fun planejamentoVazioTemPadroes() {
        val p = Conversores.planejamento(emptyMap())
        assertTrue(p.rendas.isEmpty())
        assertNull(p.classificacaoTributosId)
        assertNull(p.inicioControle)
        assertEquals(0.0, p.reservaInicial, 0.0)
        assertEquals(0.0, p.baseLiquida, 0.0)
    }

    @Test
    fun idaEVoltaDoPlanejamento() {
        val original = Conversores.planejamento(
            mapOf(
                "rendas" to listOf(
                    mapOf("pessoa" to "Pessoa A", "valorBaseBruto" to 10000L, "percentualTributos" to 15L),
                    mapOf("pessoa" to "Pessoa B", "valorBaseBruto" to 5000.0, "percentualTributos" to 0.0)
                ),
                "classificacaoTributosId" to "t",
                "inicioControle" to "2027-01",
                "reservaInicial" to 2000.0
            )
        )
        assertEquals(13500.0, original.baseLiquida, 0.001)
        assertEquals(original, Conversores.planejamento(Conversores.dadosPlanejamento(original)))
    }
}
