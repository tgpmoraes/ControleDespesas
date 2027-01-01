package com.tgpmoraes.controledespesas.domain.planejamento

import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.DespesaRecorrente
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.Receita
import com.tgpmoraes.controledespesas.data.model.RegistroFechamento
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao
import com.tgpmoraes.controledespesas.domain.ciclos.CiclosCartao
import com.tgpmoraes.controledespesas.domain.ciclos.HistoricoCiclos
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

/** Uma linha da composição de uma conta; [valor] já com o sinal. */
data class LinhaConta(val descricao: String, val valor: Double)

/** Classificação no mês atual, com os valores usados nas contas. */
data class SituacaoClassificacao(
    val classificacao: Classificacao,
    /** Meta vigente no mês. */
    val meta: Double,
    val gasto: Double,
    /** Disponível do mês (saldo + crédito das receitas). */
    val disponivel: Double
) {
    val tipo: TipoClassificacao get() = classificacao.tipoEfetivo

    /** O que foi pago além da reserva de uma provisão. */
    val pagoAlemDaReserva: Double get() = min(gasto, max(0.0, gasto - disponivel))
}

data class ResultadoLivre(
    val livre: Double,
    val sobraPrevista: Double,
    val composicaoLivre: List<LinhaConta>,
    val composicaoSobra: List<LinhaConta>
)

data class RitmoClassificacao(val gasto: Double, val esperado: Double) {
    /** Positivo: abaixo do previsto (sobrou); negativo: acima. */
    val diferenca: Double get() = centavos(esperado - gasto)
}

data class RitmoAno(
    /** Primeiro mês contado. */
    val desde: MesRef,
    /** Meses fechados (com registro) que entraram na conta. */
    val mesesFechados: List<MesRef>,
    val porClassificacao: Map<String, RitmoClassificacao>
) {
    val gasto: Double get() = centavos(porClassificacao.values.sumOf { it.gasto })
    val esperado: Double get() = centavos(porClassificacao.values.sumOf { it.esperado })
    val diferenca: Double get() = centavos(esperado - gasto)
}

/** Gasto já lançado (ou recorrente a gerar) em um mês futuro. */
data class Lancamento(
    val classificacaoId: String?,
    val mes: MesRef,
    val valor: Double,
    val recorrente: Boolean
)

data class LinhaProjecao(
    val classificacaoId: String?,
    val nome: String,
    val tipo: TipoClassificacao?,
    val meta: Double,
    val lancado: Double,
    val comprometido: Double
)

data class MesProjetado(
    val mes: MesRef,
    val linhas: List<LinhaProjecao>,
    val totalComprometido: Double,
    val sobra: Double
)

data class ProjecaoProvisao(
    val classificacaoId: String,
    val nome: String,
    val saldoAtual: Double,
    /** Saldo ao fim de cada mês projetado. */
    val saldos: List<Pair<MesRef, Double>>
) {
    val primeiroNegativo: MesRef? get() = saldos.firstOrNull { it.second < 0 }?.first
}

data class Projecao(
    val meses: List<MesProjetado>,
    val provisoes: List<ProjecaoProvisao>
) {
    val maisApertado: MesProjetado? get() = meses.minByOrNull { it.sobra }
}

private fun centavos(valor: Double) = Math.round(valor * 100) / 100.0

/**
 * Contas do topo do painel, sem Firestore nem tela. Todas recebem os
 * dados já lidos; "a definir" conta como variável.
 */
object PainelPlanejamento {

    const val SEM_CLASSIFICACAO = "Sem classificação"

    // ------------------------------------------------------------------
    // 3.1 Livre neste mês e sobra prevista
    // ------------------------------------------------------------------

    /**
     * livre = base líquida
     *       - soma, nos fixos, de max(meta, gasto)
     *       - soma, nas provisões, da meta (o que é guardado no mês)
     *       - soma, nas provisões, do que foi pago além da reserva
     *       - gasto nos variáveis e sem classificação
     *
     * Ressarcíveis ficam fora: o gasto é devolvido depois.
     *
     * A sobra prevista troca o gasto de cada variável por max(meta, gasto).
     */
    fun calcularLivre(
        baseLiquida: Double,
        situacoes: List<SituacaoClassificacao>,
        gastoSemClassificacao: Double
    ): ResultadoLivre {
        val livre = mutableListOf(LinhaConta("Base líquida", baseLiquida))
        val sobra = mutableListOf(LinhaConta("Base líquida", baseLiquida))

        for (s in situacoes.sortedWith(compareBy({ it.tipo.ordinal }, { it.classificacao.nome.lowercase() }))) {
            val nome = s.classificacao.nome
            when (s.tipo) {
                TipoClassificacao.FIXO -> {
                    val linha = LinhaConta("$nome (fixo: maior entre meta e gasto)", -max(s.meta, s.gasto))
                    livre += linha
                    sobra += linha
                }
                TipoClassificacao.PROVISAO -> {
                    val guardado = LinhaConta("$nome (provisão: guardado no mês)", -s.meta)
                    livre += guardado
                    sobra += guardado
                    if (s.pagoAlemDaReserva > 0) {
                        val alem = LinhaConta("$nome (pago além da reserva)", -s.pagoAlemDaReserva)
                        livre += alem
                        sobra += alem
                    }
                }
                TipoClassificacao.VARIAVEL -> {
                    val rotulo = if (s.classificacao.tipo == null) "a definir" else "variável"
                    livre += LinhaConta("$nome ($rotulo: gasto)", -s.gasto)
                    sobra += LinhaConta("$nome ($rotulo: maior entre meta e gasto)", -max(s.meta, s.gasto))
                }
                // O gasto volta com o ressarcimento: não entra no livre.
                TipoClassificacao.RESSARCIVEL -> Unit
            }
        }
        if (gastoSemClassificacao != 0.0) {
            val linha = LinhaConta(SEM_CLASSIFICACAO, -gastoSemClassificacao)
            livre += linha
            sobra += linha
        }
        return ResultadoLivre(
            livre = centavos(livre.sumOf { it.valor }),
            sobraPrevista = centavos(sobra.sumOf { it.valor }),
            composicaoLivre = livre,
            composicaoSobra = sobra
        )
    }

    // ------------------------------------------------------------------
    // 3.2 Ritmo do ano (só variáveis)
    // ------------------------------------------------------------------

    /**
     * Gasto: fechamentos.gasto dos meses fechados do ano, mais o mês atual.
     * Esperado: as metas desses meses, mais a meta do mês atual
     * proporcional aos dias corridos (hoje incluído).
     *
     * A meta que valeu em M é a metaCreditada do registro de M-1; sem esse
     * registro, a meta vigente em M. Só contam meses com registro, a partir
     * de [inicioControle] (e do mês de janeiro do ano atual).
     *
     * @return null se o controle ainda não começou.
     */
    fun calcularRitmo(
        hoje: LocalDate,
        inicioControle: MesRef,
        classificacoes: List<Classificacao>,
        registros: List<RegistroFechamento>,
        gastoAtual: Map<String, Double>
    ): RitmoAno? {
        val mesAtual = MesRef.de(hoje)
        val desde = maxOf(inicioControle, MesRef(hoje.year, 1))
        if (desde > mesAtual) return null

        val porChave = registros.associateBy { it.classificacaoId to MesRef(it.ano, it.mes) }
        val fracao = hoje.dayOfMonth.toDouble() / mesAtual.diasNoMes
        val mesesContados = sortedSetOf<MesRef>()

        val variaveis = classificacoes.filter { it.tipoEfetivo == TipoClassificacao.VARIAVEL }
        val resultado = variaveis.associate { c ->
            var gasto = 0.0
            var esperado = 0.0
            var m = desde
            while (m < mesAtual) {
                val registro = porChave[c.id to m]
                if (registro != null) {
                    mesesContados += m
                    gasto += registro.gasto
                    esperado += porChave[c.id to m.anterior()]?.metaCreditada ?: c.metaVigente(m)
                }
                m = m.seguinte()
            }
            gasto += gastoAtual[c.id] ?: 0.0
            esperado += c.metaVigente(mesAtual) * fracao
            c.id to RitmoClassificacao(centavos(gasto), centavos(esperado))
        }
        return RitmoAno(desde, mesesContados.toList(), resultado)
    }

    // ------------------------------------------------------------------
    // 3.3 Próximos 12 meses
    // ------------------------------------------------------------------

    /** Mês (da fatura, para cartões; civil, para débito) de uma data. */
    fun mesDoGasto(
        data: LocalDate,
        fonteId: String?,
        fontes: List<Fonte>,
        historico: HistoricoCiclos
    ): MesRef {
        val fonte = fontes.find { it.id == fonteId }
        val diaFonte = fonte?.diaInicioCiclo ?: return MesRef.de(data)
        return CiclosCartao.mesDaFatura(historico.daFonte(fonte.id), diaFonte, data)
    }

    /**
     * Gastos dos [meses] meses seguintes a [mesAtual]: as despesas já
     * lançadas (parcelas, com o ciclo de cada cartão) e as recorrentes
     * ativas, que ainda não foram geradas. A Cloud Function gera cada
     * recorrente no dia 1º do mês; ela não é somada se já houver despesa
     * gerada por ela no mesmo mês.
     */
    fun lancamentosFuturos(
        mesAtual: MesRef,
        despesas: List<Despesa>,
        recorrentes: List<DespesaRecorrente>,
        fontes: List<Fonte>,
        historico: HistoricoCiclos,
        meses: Int = 12,
        fuso: ZoneId = ZoneId.systemDefault()
    ): List<Lancamento> {
        val ultimo = mesAtual.mais(meses)
        fun dentro(m: MesRef) = m > mesAtual && m <= ultimo

        val lancadas = despesas.map { d ->
            val data = Instant.ofEpochMilli(d.data).atZone(fuso).toLocalDate()
            d to mesDoGasto(data, d.fonteId, fontes, historico)
        }.filter { dentro(it.second) }

        val geradas = lancadas.mapNotNull { (d, m) -> d.recorrenteId?.let { it to m } }.toSet()

        val futuras = recorrentes.filter { it.ativa }.flatMap { r ->
            (1..meses).mapNotNull { k ->
                val civil = mesAtual.mais(k)
                val m = mesDoGasto(LocalDate.of(civil.ano, civil.mes, 1), r.fonteId, fontes, historico)
                if (!dentro(m) || (r.id to m) in geradas) null
                else Lancamento(r.classificacaoId, m, r.valor, recorrente = true)
            }
        }

        return lancadas.map { (d, m) -> Lancamento(d.classificacaoId, m, d.valor, recorrente = false) } + futuras
    }

    /**
     * Para cada mês seguinte ao atual:
     * - fixo ou variável: max(meta vigente, lançado + recorrentes);
     * - provisão: a meta vigente;
     * - sem classificação: o lançado;
     * - sobra = base líquida - total comprometido.
     *
     * Cada provisão tem o saldo projetado: saldo atual, mais metas e
     * créditos estimados pela renda base, menos o lançado no mês.
     *
     * @param reservadoAtual saldo de cada provisão hoje (disponível - gasto).
     * @param creditoEstimado crédito mensal estimado por classificação
     *   (os tributos das rendas base, na classificação de tributos).
     */
    fun projetar(
        mesAtual: MesRef,
        baseLiquida: Double,
        classificacoes: List<Classificacao>,
        lancamentos: List<Lancamento>,
        reservadoAtual: Map<String, Double>,
        creditoEstimado: Map<String, Double>,
        meses: Int = 12
    ): Projecao {
        val ids = classificacoes.map { it.id }.toSet()
        val lancadoPor = lancamentos.groupBy { (if (it.classificacaoId in ids) it.classificacaoId else null) to it.mes }
            .mapValues { (_, l) -> l.sumOf { it.valor } }

        val mesesProjetados = (1..meses).map { k ->
            val m = mesAtual.mais(k)
            val linhas = classificacoes.map { c ->
                val meta = c.metaVigente(m)
                val lancado = centavos(lancadoPor[c.id to m] ?: 0.0)
                val comprometido = when (c.tipoEfetivo) {
                    TipoClassificacao.PROVISAO -> meta
                    TipoClassificacao.RESSARCIVEL -> 0.0
                    else -> max(meta, lancado)
                }
                LinhaProjecao(c.id, c.nome, c.tipoEfetivo, meta, lancado, comprometido)
            }.toMutableList()
            val semClassificacao = centavos(lancadoPor[null to m] ?: 0.0)
            if (semClassificacao > 0) {
                linhas += LinhaProjecao(null, SEM_CLASSIFICACAO, null, 0.0, semClassificacao, semClassificacao)
            }
            val total = centavos(linhas.sumOf { it.comprometido })
            MesProjetado(m, linhas, total, centavos(baseLiquida - total))
        }

        val provisoes = classificacoes.filter { it.tipoEfetivo == TipoClassificacao.PROVISAO }.map { c ->
            var saldo = reservadoAtual[c.id] ?: 0.0
            val saldos = (1..meses).map { k ->
                val m = mesAtual.mais(k)
                saldo += c.metaVigente(m) + (creditoEstimado[c.id] ?: 0.0) - (lancadoPor[c.id to m] ?: 0.0)
                m to centavos(saldo)
            }
            ProjecaoProvisao(c.id, c.nome, reservadoAtual[c.id] ?: 0.0, saldos)
        }
        return Projecao(mesesProjetados, provisoes)
    }

    /** Crédito mensal estimado pelas rendas base, na classificação de tributos. */
    fun creditoEstimado(planejamento: Planejamento): Map<String, Double> {
        val id = planejamento.classificacaoTributosId ?: return emptyMap()
        return mapOf(id to centavos(planejamento.rendas.sumOf { it.tributosEstimados }))
    }

    // ------------------------------------------------------------------
    // 3.4 Receita real e reserva
    // ------------------------------------------------------------------

    /** Líquido recebido no mês civil [mes]. */
    fun liquidoRecebido(receitas: List<Receita>, mes: MesRef, fuso: ZoneId = ZoneId.systemDefault()): Double =
        centavos(receitas.filter { MesRef.deMillis(it.data, fuso) == mes }.sumOf { it.valorLiquido })

    /**
     * reservaInicial mais a soma de (líquido recebido - base líquida) nos
     * meses encerrados desde [inicioControle]. Informativo: não entra no
     * livre.
     */
    fun calcularReserva(
        reservaInicial: Double,
        inicioControle: MesRef,
        mesAtual: MesRef,
        baseLiquida: Double,
        receitas: List<Receita>,
        fuso: ZoneId = ZoneId.systemDefault()
    ): Double {
        var total = reservaInicial
        var m = inicioControle
        while (m < mesAtual) {
            total += liquidoRecebido(receitas, m, fuso) - baseLiquida
            m = m.seguinte()
        }
        return centavos(total)
    }

    // ------------------------------------------------------------------
    // 3.5 Cartões de provisão
    // ------------------------------------------------------------------

    /** Próxima despesa com data futura na classificação, se houver. */
    fun proximoPagamento(despesas: List<Despesa>, classificacaoId: String, agora: Long): Despesa? =
        despesas.filter { it.classificacaoId == classificacaoId && it.data > agora }.minByOrNull { it.data }

    /** "Rever meta" quando revisarEm é o mês atual ou anterior. */
    fun precisaRever(classificacao: Classificacao, mesAtual: MesRef): Boolean =
        MesRef.ler(classificacao.revisarEm)?.let { it <= mesAtual } ?: false
}
