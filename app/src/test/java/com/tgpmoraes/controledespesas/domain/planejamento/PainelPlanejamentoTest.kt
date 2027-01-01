package com.tgpmoraes.controledespesas.domain.planejamento

import com.tgpmoraes.controledespesas.data.model.AjusteMeta
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.DespesaRecorrente
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.Receita
import com.tgpmoraes.controledespesas.data.model.RegistroFechamento
import com.tgpmoraes.controledespesas.data.model.RendaBase
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao.FIXO
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao.PROVISAO
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao.RESSARCIVEL
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao.VARIAVEL
import com.tgpmoraes.controledespesas.domain.ciclos.HistoricoCiclos
import com.tgpmoraes.controledespesas.domain.util.MesRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Valores fictícios. */
class PainelPlanejamentoTest {

    private val fuso = ZoneId.of("America/Sao_Paulo")
    private fun millis(data: String) = LocalDate.parse(data).atStartOfDay(fuso).toInstant().toEpochMilli()

    private val aluguel = Classificacao(id = "alu", nome = "Aluguel", metaMensal = 2000.0, tipo = FIXO)
    private val mercado = Classificacao(id = "mer", nome = "Mercado", metaMensal = 1500.0, tipo = VARIAVEL)
    private val lazer = Classificacao(id = "laz", nome = "Lazer", metaMensal = 500.0) // a definir
    private val tributos = Classificacao(id = "tri", nome = "Tributos", metaMensal = 100.0, tipo = PROVISAO)
    private val ipva = Classificacao(id = "ipv", nome = "IPVA", metaMensal = 200.0, tipo = PROVISAO)
    private val terceiros = Classificacao(id = "ter", nome = "Terceiros", metaMensal = 0.0, tipo = RESSARCIVEL)

    private fun s(c: Classificacao, gasto: Double, disponivel: Double = c.metaMensal) =
        SituacaoClassificacao(c, c.metaMensal, gasto, disponivel)

    // --- 3.1 Livre e sobra prevista ---

    @Test
    fun fixoAcimaDaMetaContaOGasto() {
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(aluguel, 2100.0)), 0.0)
        assertEquals(7900.0, r.livre, 0.0)
        assertEquals(7900.0, r.sobraPrevista, 0.0)
    }

    @Test
    fun fixoAindaNaoPagoContaAMeta() {
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(aluguel, 0.0)), 0.0)
        assertEquals(8000.0, r.livre, 0.0)
    }

    @Test
    fun provisaoCobertaNaoReduzOLivre() {
        // Disponível 900 (reserva), pagou 800: só a meta guardada sai do livre.
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(ipva, 800.0, 900.0)), 0.0)
        assertEquals(9800.0, r.livre, 0.0)
        assertEquals(2, r.composicaoLivre.size)
    }

    @Test
    fun provisaoParcialmenteCobertaTiraOExcedente() {
        // Disponível 900, pagou 1000: 100 além da reserva.
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(ipva, 1000.0, 900.0)), 0.0)
        assertEquals(9700.0, r.livre, 0.0)
        assertEquals(-100.0, r.composicaoLivre.last().valor, 0.0)
    }

    @Test
    fun provisaoJaNegativaTiraTodoOPagamento() {
        // Disponível -50 (já estourada), pagou 300: os 300 saem do livre.
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(ipva, 300.0, -50.0)), 0.0)
        assertEquals(10000.0 - 200.0 - 300.0, r.livre, 0.0)
    }

    @Test
    fun variavelAbaixoEAcimaDaMeta() {
        val abaixo = PainelPlanejamento.calcularLivre(10000.0, listOf(s(mercado, 400.0)), 0.0)
        assertEquals(9600.0, abaixo.livre, 0.0)
        // Sobra prevista: conta a meta inteira, que ainda vai ser gasta.
        assertEquals(8500.0, abaixo.sobraPrevista, 0.0)

        val acima = PainelPlanejamento.calcularLivre(10000.0, listOf(s(mercado, 1700.0)), 0.0)
        assertEquals(8300.0, acima.livre, 0.0)
        assertEquals(8300.0, acima.sobraPrevista, 0.0)
    }

    @Test
    fun aDefinirESemClassificacaoContamComoVariavel() {
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(lazer, 100.0)), 50.0)
        assertEquals(9850.0, r.livre, 0.0)
        assertEquals(10000.0 - 500.0 - 50.0, r.sobraPrevista, 0.0)
        assertTrue(r.composicaoLivre.any { it.descricao.contains("a definir") })
    }

    @Test
    fun composicaoSomaOLivre() {
        val r = PainelPlanejamento.calcularLivre(
            12345.67,
            listOf(s(aluguel, 0.0), s(mercado, 321.45), s(tributos, 0.0, 400.0), s(ipva, 950.0, 900.0)),
            10.0
        )
        assertEquals(r.livre, Math.round(r.composicaoLivre.sumOf { it.valor } * 100) / 100.0, 0.0)
        assertEquals(12345.67 - 2000 - 321.45 - 100 - 200 - 50 - 10, r.livre, 0.001)
    }

    // --- 3.2 Ritmo ---

    private fun registro(c: Classificacao, ano: Int, mes: Int, gasto: Double, metaCreditada: Double) =
        RegistroFechamento(c.id, ano, mes, saldoInicial = 0.0, gasto = gasto, metaCreditada = metaCreditada)

    @Test
    fun mesesAcimaEAbaixoSeCompensam() {
        // Meta 1500. Janeiro: 1800 (300 acima). Fevereiro: 1200 (300 abaixo).
        val registros = listOf(
            registro(mercado, 2026, 12, 0.0, 1500.0),
            registro(mercado, 2027, 1, 1800.0, 1500.0),
            registro(mercado, 2027, 2, 1200.0, 1500.0)
        )
        // 31/03: mês inteiro corrido, gasto 1500 = meta.
        val r = PainelPlanejamento.calcularRitmo(
            LocalDate.of(2027, 3, 31), MesRef(2026, 12), listOf(mercado, aluguel), registros,
            mapOf("mer" to 1500.0)
        )!!
        assertEquals(MesRef(2027, 1), r.desde)
        assertEquals(listOf(MesRef(2027, 1), MesRef(2027, 2)), r.mesesFechados)
        assertEquals(0.0, r.diferenca, 0.0)
        assertEquals(setOf("mer"), r.porClassificacao.keys)
    }

    @Test
    fun metaQueValeuVemDoRegistroDoMesAnterior() {
        // A meta mudou para 2000 depois; o esperado de fevereiro usa a
        // metaCreditada no fechamento de janeiro (1500).
        val c = mercado.copy(metaMensal = 2000.0)
        val registros = listOf(
            registro(c, 2027, 1, 1000.0, 1500.0),
            registro(c, 2027, 2, 1000.0, 2000.0)
        )
        val r = PainelPlanejamento.calcularRitmo(
            LocalDate.of(2027, 3, 1), MesRef(2027, 1), listOf(c), registros, emptyMap()
        )!!
        // Janeiro sem registro anterior: meta vigente (2000). Fevereiro: 1500.
        // Março, dia 1: 2000 / 31.
        assertEquals(2000.0 + 1500.0 + 2000.0 / 31, r.esperado, 0.01)
        assertEquals(2000.0, r.gasto, 0.0)
    }

    @Test
    fun semHistoricoNoPrimeiroDiaDoMes() {
        val r = PainelPlanejamento.calcularRitmo(
            LocalDate.of(2027, 1, 1), MesRef(2027, 1), listOf(mercado), emptyList(), mapOf("mer" to 100.0)
        )!!
        assertTrue(r.mesesFechados.isEmpty())
        // 1 dia de 31: 1500 / 31 = 48,39 esperado; gastou 100.
        assertEquals(48.39, r.esperado, 0.0)
        assertEquals(-51.61, r.diferenca, 0.0)
    }

    @Test
    fun ritmoAntesDoInicioDoControle() {
        assertNull(
            PainelPlanejamento.calcularRitmo(
                LocalDate.of(2027, 1, 10), MesRef(2027, 3), listOf(mercado), emptyList(), emptyMap()
            )
        )
    }

    @Test
    fun ritmoIgnoraMesesSemRegistroEAnterioresAoInicio() {
        val registros = listOf(
            registro(mercado, 2027, 1, 9999.0, 1500.0), // antes do início
            registro(mercado, 2027, 3, 1000.0, 1500.0)
        )
        val r = PainelPlanejamento.calcularRitmo(
            LocalDate.of(2027, 4, 30), MesRef(2027, 2), listOf(mercado), registros, emptyMap()
        )!!
        assertEquals(listOf(MesRef(2027, 3)), r.mesesFechados)
        assertEquals(1000.0, r.gasto, 0.0)
        assertEquals(3000.0, r.esperado, 0.0)
    }

    // --- 3.3 Projeção ---

    private val cartao = Fonte(id = "cartao", nome = "Cartão", diaInicioCiclo = 10)
    private val conta = Fonte(id = "conta", nome = "Conta")

    @Test
    fun parcelasQueTerminamRecorrentesAjusteECicloDeCartao() {
        val mesAtual = MesRef(2026, 12)
        val historico = HistoricoCiclos(mapOf("cartao" to mapOf(MesRef(2027, 2) to 5)))
        val lazerComAjuste = lazer.copy(tipo = VARIAVEL, ajustesMeta = listOf(AjusteMeta("2027-03", 800.0)))

        val despesas = listOf(
            // Parcelas de 300 no cartão: 12/12 (fatura de jan), 12/01 (fev), 12/02 (mar: dia 5 em fev).
            Despesa(classificacaoId = "laz", fonteId = "cartao", valor = 300.0, data = millis("2026-12-12")),
            Despesa(classificacaoId = "laz", fonteId = "cartao", valor = 300.0, data = millis("2027-01-12")),
            Despesa(classificacaoId = "laz", fonteId = "cartao", valor = 300.0, data = millis("2027-02-12")),
            // Do mês atual: fica de fora.
            Despesa(classificacaoId = "laz", fonteId = "cartao", valor = 999.0, data = millis("2026-12-01")),
            // IPVA em fevereiro, no débito.
            Despesa(classificacaoId = "ipv", fonteId = "conta", valor = 900.0, data = millis("2027-02-20"))
        )
        val recorrentes = listOf(
            DespesaRecorrente(id = "r1", classificacaoId = "alu", fonteId = "conta", valor = 2100.0, ativa = true),
            DespesaRecorrente(id = "r2", classificacaoId = "laz", fonteId = "conta", valor = 50.0, ativa = false)
        )

        val lancamentos = PainelPlanejamento.lancamentosFuturos(
            mesAtual, despesas, recorrentes, listOf(cartao, conta), historico, fuso = fuso
        )
        // 3 parcelas + 1 IPVA + 12 recorrentes ativas.
        assertEquals(16, lancamentos.size)

        val projecao = PainelPlanejamento.projetar(
            mesAtual, 10000.0, listOf(aluguel, lazerComAjuste, ipva), lancamentos,
            reservadoAtual = mapOf("ipv" to 500.0), creditoEstimado = emptyMap()
        )
        val jan = projecao.meses[0]
        assertEquals(MesRef(2027, 1), jan.mes)
        // Aluguel: max(2000, 2100 recorrente) = 2100. Lazer: max(500, 300) = 500. IPVA: meta 200.
        assertEquals(2800.0, jan.totalComprometido, 0.0)
        assertEquals(7200.0, jan.sobra, 0.0)

        val mar = projecao.meses[2]
        // Lazer em março: meta ajustada 800 > 300 lançado.
        assertEquals(800.0, mar.linhas.single { it.classificacaoId == "laz" }.comprometido, 0.0)
        assertEquals(300.0, mar.linhas.single { it.classificacaoId == "laz" }.lancado, 0.0)
        // Abril em diante: parcelas terminaram.
        assertEquals(0.0, projecao.meses[3].linhas.single { it.classificacaoId == "laz" }.lancado, 0.0)

        // IPVA: 500 + 200 (jan) = 700; + 200 - 900 (fev) = 0; + 200 (mar) = 200.
        val p = projecao.provisoes.single()
        assertEquals(700.0, p.saldos[0].second, 0.0)
        assertEquals(0.0, p.saldos[1].second, 0.0)
        assertNull(p.primeiroNegativo)
        assertEquals(12, projecao.meses.size)
    }

    @Test
    fun ressarcivelFicaForaDoLivreEDaSobra() {
        // Gastou 543 e ainda não foi ressarcido (disponível 0).
        val r = PainelPlanejamento.calcularLivre(10000.0, listOf(s(terceiros, 543.0, 0.0), s(mercado, 100.0)), 0.0)
        assertEquals(9900.0, r.livre, 0.0)
        assertEquals(8500.0, r.sobraPrevista, 0.0)
        assertTrue(r.composicaoLivre.none { it.descricao.startsWith("Terceiros") })
    }

    @Test
    fun ressarcivelNaoComprometeOsProximosMeses() {
        val lancamentos = listOf(Lancamento("ter", MesRef(2027, 2), 300.0, recorrente = false))
        val projecao = PainelPlanejamento.projetar(
            MesRef(2027, 1), 5000.0, listOf(terceiros), lancamentos,
            reservadoAtual = emptyMap(), creditoEstimado = emptyMap()
        )
        val fev = projecao.meses.first { it.mes == MesRef(2027, 2) }
        assertEquals(0.0, fev.linhas.single().comprometido, 0.0)
        assertEquals(300.0, fev.linhas.single().lancado, 0.0)
        assertEquals(5000.0, fev.sobra, 0.0)
        assertTrue(projecao.provisoes.isEmpty())
    }

    @Test
    fun provisaoAvisaOPrimeiroMesNegativoEMesMaisApertado() {
        val lancamentos = listOf(Lancamento("ipv", MesRef(2027, 2), 1200.0, recorrente = false))
        val projecao = PainelPlanejamento.projetar(
            MesRef(2026, 12), 5000.0, listOf(ipva), lancamentos,
            reservadoAtual = mapOf("ipv" to 100.0), creditoEstimado = emptyMap()
        )
        assertEquals(MesRef(2027, 2), projecao.provisoes.single().primeiroNegativo)
        // Provisão compromete só a meta: todos os meses têm a mesma sobra.
        assertEquals(4800.0, projecao.maisApertado!!.sobra, 0.0)
    }

    @Test
    fun recorrenteJaGeradaNoMesNaoEContadaDuasVezes() {
        val despesas = listOf(
            Despesa(classificacaoId = "alu", fonteId = "conta", valor = 2100.0, data = millis("2027-01-01"), recorrenteId = "r1")
        )
        val recorrentes = listOf(DespesaRecorrente(id = "r1", classificacaoId = "alu", fonteId = "conta", valor = 2100.0))
        val l = PainelPlanejamento.lancamentosFuturos(
            MesRef(2026, 12), despesas, recorrentes, listOf(conta), HistoricoCiclos(), meses = 2, fuso = fuso
        )
        assertEquals(2, l.size)
        assertEquals(1, l.count { it.mes == MesRef(2027, 1) })
    }

    @Test
    fun creditoEstimadoDasRendas() {
        val p = Planejamento(
            rendas = listOf(RendaBase("Pessoa A", 10000.0, 15.0), RendaBase("Pessoa B", 6000.0, 0.0)),
            classificacaoTributosId = "tri"
        )
        assertEquals(mapOf("tri" to 1500.0), PainelPlanejamento.creditoEstimado(p))
        assertEquals(14500.0, p.baseLiquida, 0.0)
        assertTrue(PainelPlanejamento.creditoEstimado(Planejamento()).isEmpty())
    }

    // --- 3.4 Reserva ---

    private fun receita(data: String, bruto: Double, tributos: Double) =
        Receita(valorBruto = bruto, valorTributos = tributos, data = millis(data))

    @Test
    fun reservaComMesAcimaEMesAbaixoDaBase() {
        val receitas = listOf(
            receita("2027-01-05", 12000.0, 1800.0), // líquido 10200: 1200 acima
            receita("2027-02-05", 9000.0, 1350.0), // líquido 7650: 1350 abaixo
            receita("2027-03-05", 20000.0, 0.0) // mês atual: não entra
        )
        val reserva = PainelPlanejamento.calcularReserva(
            2000.0, MesRef(2027, 1), MesRef(2027, 3), 9000.0, receitas, fuso
        )
        assertEquals(2000.0 + 1200.0 - 1350.0, reserva, 0.0)
        assertEquals(20000.0, PainelPlanejamento.liquidoRecebido(receitas, MesRef(2027, 3), fuso), 0.0)
    }

    @Test
    fun reservaNoPrimeiroMesDoControle() {
        assertEquals(
            500.0,
            PainelPlanejamento.calcularReserva(500.0, MesRef(2027, 3), MesRef(2027, 3), 9000.0, emptyList(), fuso),
            0.0
        )
    }

    // --- 3.5 Provisão ---

    @Test
    fun proximoPagamentoERevisao() {
        val agora = millis("2026-12-15")
        val despesas = listOf(
            Despesa(id = "a", classificacaoId = "ipv", valor = 1.0, data = millis("2026-12-10")),
            Despesa(id = "b", classificacaoId = "ipv", valor = 2.0, data = millis("2027-02-01")),
            Despesa(id = "c", classificacaoId = "ipv", valor = 3.0, data = millis("2027-01-20")),
            Despesa(id = "d", classificacaoId = "mer", valor = 4.0, data = millis("2026-12-20"))
        )
        assertEquals("c", PainelPlanejamento.proximoPagamento(despesas, "ipv", agora)?.id)
        assertNull(PainelPlanejamento.proximoPagamento(despesas, "alu", agora))

        assertTrue(PainelPlanejamento.precisaRever(ipva.copy(revisarEm = "2026-12"), MesRef(2026, 12)))
        assertTrue(PainelPlanejamento.precisaRever(ipva.copy(revisarEm = "2026-06"), MesRef(2026, 12)))
        assertFalse(PainelPlanejamento.precisaRever(ipva.copy(revisarEm = "2027-01"), MesRef(2026, 12)))
        assertFalse(PainelPlanejamento.precisaRever(ipva, MesRef(2026, 12)))
    }

    // --- Sem planejamento preenchido ---

    @Test
    fun semPlanejamentoNadaQuebra() {
        val vazio = Planejamento()
        assertEquals(0.0, vazio.baseLiquida, 0.0)
        assertTrue(PainelPlanejamento.creditoEstimado(vazio).isEmpty())
        // Classificações antigas, sem tipo: tudo como variável.
        val antigas = listOf(Classificacao(id = "x", nome = "X", metaMensal = 300.0))
        val r = PainelPlanejamento.calcularLivre(vazio.baseLiquida, listOf(s(antigas[0], 120.0)), 0.0)
        assertEquals(-120.0, r.livre, 0.0)
        assertEquals(-300.0, r.sobraPrevista, 0.0)
        val p = PainelPlanejamento.projetar(MesRef(2026, 12), 0.0, antigas, emptyList(), emptyMap(), emptyMap())
        assertTrue(p.provisoes.isEmpty())
        assertEquals(-300.0, p.meses.first().sobra, 0.0)
    }
}
