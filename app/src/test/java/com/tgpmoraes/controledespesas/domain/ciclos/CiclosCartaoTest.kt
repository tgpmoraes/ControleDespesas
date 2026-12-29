package com.tgpmoraes.controledespesas.domain.ciclos

import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.TimeZone

class CiclosCartaoTest {

    private fun m(ano: Int, mes: Int) = MesRef(ano, mes)
    private fun d(texto: String) = LocalDate.parse(texto)

    // --- Mesmos casos de "ciclo dos cartões" em functions/test/fechamento.test.ts ---

    /** ano, mês, dia de M, dia de M-1, início, fim (exclusivo). */
    private val casos = listOf(
        listOf(2027, 1, 5, 28, "2026-12-28", "2027-01-05"),
        listOf(2026, 11, 10, 10, "2026-10-10", "2026-11-10"),
        listOf(2027, 1, 15, 15, "2026-12-15", "2027-01-15"),
        listOf(2027, 2, 31, 31, "2027-01-31", "2027-02-28"),
        listOf(2027, 3, 30, 30, "2027-02-28", "2027-03-30"),
        listOf(2027, 3, 31, 29, "2027-02-28", "2027-03-31"),
        listOf(2028, 2, 30, 30, "2028-01-30", "2028-02-29"),
        listOf(2028, 3, 29, 29, "2028-02-29", "2028-03-29"),
        listOf(2027, 5, 31, 31, "2027-04-30", "2027-05-31")
    )

    @Test
    fun casosCompartilhadosComAsFunctions() {
        for (c in casos) {
            val f = CiclosCartao.fatura(m(c[0] as Int, c[1] as Int), c[2] as Int, c[3] as Int)
            assertEquals("caso $c", d(c[4] as String), f.inicio)
            assertEquals("caso $c", d(c[5] as String), f.fimExclusivo)
        }
    }

    /** Cálculo de antes, com Calendar (transbordava nos dias 29 a 31). */
    private fun periodoAntigo(diaFim: Int, diaInicio: Int, ano: Int, mes: Int): Pair<Long, Long> {
        val fim = Calendar.getInstance().apply {
            set(ano, mes - 1, diaFim, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val inicio = Calendar.getInstance().apply {
            timeInMillis = fim.timeInMillis
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, diaInicio)
        }
        return inicio.timeInMillis to fim.timeInMillis
    }

    @Test
    fun diasDe1a28ContinuamIdenticos() {
        val padrao = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"))
        try {
            for (dia in 1..28) for ((ano, mes) in listOf(2026 to 1, 2026 to 3, 2027 to 1, 2028 to 3)) {
                assertEquals(
                    periodoAntigo(dia, dia, ano, mes),
                    DateUtils.calcularPeriodoCiclo(dia, dia, ano, mes, ZoneId.of("America/Sao_Paulo"))
                )
            }
        } finally {
            TimeZone.setDefault(padrao)
        }
    }

    @Test
    fun fevereiroComDias29a31() {
        for (dia in 29..31) {
            assertEquals(d("2027-02-28"), CiclosCartao.fatura(m(2027, 2), dia, dia).fimExclusivo)
            assertEquals(d("2027-02-28"), CiclosCartao.fatura(m(2027, 3), dia, dia).inicio)
        }
        assertEquals(d("2028-02-29"), CiclosCartao.fatura(m(2028, 2), 31, 31).fimExclusivo)
    }

    @Test
    fun mesesSemDocumentoUsamOUltimoDiaConhecido() {
        val historico = mapOf(m(2026, 10) to 10, m(2027, 1) to 5)
        fun dia(ano: Int, mes: Int) = CiclosCartao.diaVigente(historico, 20, m(ano, mes))

        assertEquals(20, dia(2026, 9))
        assertEquals(10, dia(2026, 10))
        assertEquals(10, dia(2026, 12))
        assertEquals(5, dia(2027, 1))
        assertEquals(5, dia(2027, 6))
    }

    // --- Mudança do dia ---

    private val diaFonte = 10

    /** Faturas de vários meses, para comparar antes e depois. */
    private fun faturas(historico: Map<MesRef, Int>, diaFonte: Int, de: MesRef, ate: MesRef) =
        generateSequence(de) { it.seguinte() }.takeWhile { it <= ate }
            .associateWith { CiclosCartao.fatura(historico, diaFonte, it) }

    private fun semDiaRepetidoNemFaltando(historico: Map<MesRef, Int>, diaFonte: Int, de: MesRef, ate: MesRef) {
        val lista = faturas(historico, diaFonte, de, ate).values.toList()
        lista.zipWithNext().forEach { (a, b) -> assertEquals(a.fimExclusivo, b.inicio) }
    }

    @Test
    fun soEsteMesSemDocumentoPosterior() {
        val historico = mapOf(m(2026, 10) to 10, m(2026, 11) to 10)
        val mes = m(2026, 12)

        val mudanca = CiclosCartao.planejarMudanca(historico, diaFonte, mes, 5, AlcanceMudanca.SO_ESTE_MES)

        // M+1 é gravado com o dia que valia, para não herdar o novo.
        assertEquals(mapOf(m(2027, 1) to 10, m(2026, 12) to 5), mudanca.ciclos)
        assertNull(mudanca.novoDiaFonte)

        val (depois, fonte) = CiclosCartao.aplicar(historico, diaFonte, mudanca)
        assertEquals(d("2026-11-10") to d("2026-12-05"), CiclosCartao.fatura(depois, fonte, mes).let { it.inicio to it.fimExclusivo })
        assertEquals(d("2026-12-05") to d("2027-01-10"), CiclosCartao.fatura(depois, fonte, mes.seguinte()).let { it.inicio to it.fimExclusivo })
        // Seguintes mantidos.
        assertEquals(
            faturas(historico, diaFonte, m(2027, 2), m(2027, 6)),
            faturas(depois, fonte, m(2027, 2), m(2027, 6))
        )
        // Anteriores intactos.
        assertEquals(
            faturas(historico, diaFonte, m(2026, 6), m(2026, 11)),
            faturas(depois, fonte, m(2026, 6), m(2026, 11))
        )
        semDiaRepetidoNemFaltando(depois, fonte, m(2026, 6), m(2027, 6))
    }

    @Test
    fun soEsteMesComDocumentoPosteriorNaoOSobrescreve() {
        val historico = mapOf(m(2026, 12) to 10, m(2027, 1) to 12)
        val mudanca = CiclosCartao.planejarMudanca(historico, diaFonte, m(2026, 12), 3, AlcanceMudanca.SO_ESTE_MES)
        assertEquals(mapOf(m(2026, 12) to 3), mudanca.ciclos)
    }

    @Test
    fun desteMesEmDianteComDocumentosPosteriores() {
        val historico = mapOf(
            m(2026, 9) to 10, m(2026, 12) to 10, m(2027, 1) to 12, m(2027, 2) to 12
        )
        val mes = m(2026, 12)

        val mudanca = CiclosCartao.planejarMudanca(historico, diaFonte, mes, 31, AlcanceMudanca.DESTE_MES_EM_DIANTE)

        // M-1 (novembro) não tinha documento: grava o dia antigo.
        assertEquals(10, mudanca.ciclos[m(2026, 11)])
        assertEquals(31, mudanca.ciclos[m(2026, 12)])
        assertEquals(31, mudanca.ciclos[m(2027, 1)])
        assertEquals(31, mudanca.ciclos[m(2027, 2)])
        // Antes do primeiro documento (09/2026), os meses usavam o dia da
        // fonte: recebem o dia antigo, até 12 meses antes de M.
        assertEquals(10, mudanca.ciclos[m(2026, 8)])
        assertEquals(10, mudanca.ciclos[m(2025, 12)])
        assertNull(mudanca.ciclos[m(2025, 11)])
        assertNull(mudanca.ciclos[m(2026, 10)])
        assertEquals(31, mudanca.novoDiaFonte)

        val (depois, fonte) = CiclosCartao.aplicar(historico, diaFonte, mudanca)
        assertEquals(
            faturas(historico, diaFonte, m(2026, 1), m(2026, 11)),
            faturas(depois, fonte, m(2026, 1), m(2026, 11))
        )
        // Fevereiro: 31/01 a 27/02 (o dia 31 vira 28).
        val fev = CiclosCartao.fatura(depois, fonte, m(2027, 2))
        assertEquals(d("2027-01-31"), fev.inicio)
        assertEquals(d("2027-02-27"), fev.ultimoDia)
        semDiaRepetidoNemFaltando(depois, fonte, m(2026, 6), m(2027, 12))
    }

    @Test
    fun desteMesEmDianteSemDocumentosPosterioresNaViradaDoAno() {
        val historico = mapOf(m(2026, 12) to 10)
        val mes = m(2027, 1)

        val mudanca = CiclosCartao.planejarMudanca(historico, diaFonte, mes, 7, AlcanceMudanca.DESTE_MES_EM_DIANTE)

        assertEquals(7, mudanca.ciclos[m(2027, 1)])
        assertEquals(10, mudanca.ciclos[m(2026, 11)])
        assertNull(mudanca.ciclos[m(2026, 12)])
        assertEquals(7, mudanca.novoDiaFonte)

        val (depois, fonte) = CiclosCartao.aplicar(historico, diaFonte, mudanca)
        val jan = CiclosCartao.fatura(depois, fonte, mes)
        assertEquals(d("2026-12-10"), jan.inicio)
        assertEquals(d("2027-01-06"), jan.ultimoDia)
        // Meses seguintes, sem documento, herdam o dia novo.
        assertEquals(d("2027-01-07"), CiclosCartao.fatura(depois, fonte, m(2027, 2)).inicio)
        assertEquals(
            faturas(historico, diaFonte, m(2026, 2), m(2026, 12)),
            faturas(depois, fonte, m(2026, 2), m(2026, 12))
        )
        semDiaRepetidoNemFaltando(depois, fonte, m(2026, 6), m(2027, 12))
    }

    @Test
    fun mesDaFaturaDeUmaCompra() {
        val historico = mapOf(m(2026, 12) to 5)
        assertEquals(m(2026, 12), CiclosCartao.mesDaFatura(historico, 5, d("2026-12-04")))
        assertEquals(m(2027, 1), CiclosCartao.mesDaFatura(historico, 5, d("2026-12-05")))
        assertEquals(m(2027, 1), CiclosCartao.mesDaFatura(historico, 5, d("2027-01-04")))
    }

    // --- Consulta não grava ---

    @Test
    fun consultaDeMesesFuturosNaoAlteraOHistorico() {
        val historico = CicloFonteRepository.montarHistorico(
            listOf(
                "cartao_2026_11" to mapOf("fonteId" to "cartao", "ano" to 2026L, "mes" to 11L, "diaInicioCiclo" to 8L),
                // Documento sem os campos: lido pelo id.
                "cartao_2026_12" to mapOf("diaInicioCiclo" to 9L)
            )
        )
        val antes = historico.porFonte
        val cartao = Fonte(id = "cartao", nome = "Cartão", diaInicioCiclo = 20)

        val futura = historico.fatura(cartao, m(2027, 5))!!
        assertEquals(d("2027-04-09"), futura.inicio)
        assertEquals(d("2027-05-09"), futura.fimExclusivo)
        assertEquals(antes, historico.porFonte)
        assertEquals(mapOf(m(2026, 11) to 8, m(2026, 12) to 9), historico.daFonte("cartao"))
        assertNull(historico.fatura(Fonte(id = "debito"), m(2027, 5)))
    }
}
