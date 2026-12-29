package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import com.tgpmoraes.controledespesas.domain.planejamento.metaVigente
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.text.Collator
import java.util.Locale

/** Valor disponível de uma classificação no mês exibido. */
data class Disponivel(
    val valor: Double,
    /** Aviso sobre a origem do valor, ou null quando é o saldo real. */
    val aviso: String? = null
)

enum class TipoMes { PASSADO, ATUAL, FUTURO }

/** Regras do painel de metas, sem dependência de Firestore ou de tela. */
object PainelMetas {

    const val SEM_CLASSIFICACAO = "Sem classificação"
    const val AVISO_SEM_HISTORICO = "sem histórico de saldo"
    const val AVISO_PREVISTO = "previsto"

    fun tipoMes(ano: Int, mes: Int, anoAtual: Int, mesAtual: Int): TipoMes {
        val alvo = ano * 12 + mes
        val atual = anoAtual * 12 + mesAtual
        return when {
            alvo < atual -> TipoMes.PASSADO
            alvo > atual -> TipoMes.FUTURO
            else -> TipoMes.ATUAL
        }
    }

    /**
     * Escolhe o disponível do mês exibido. Convenção: conta_corrente.saldo
     * é o disponível do mês em aberto, já com a meta incluída, e o
     * saldoInicial de "fechamentos" é o disponível que aquele mês teve.
     * Nos dois casos soma-se o crédito das receitas do mês (provisão de
     * tributos), que só entra no saldo no fechamento.
     *
     * | Mês      | Disponível                                            |
     * |----------|-------------------------------------------------------|
     * | Atual    | conta_corrente.saldo + crédito das receitas do mês;   |
     * |          | sem documento, meta vigente + crédito                 |
     * | Passado  | saldoInicial + creditoReceitas do registro; sem       |
     * |          | registro, meta vigente com aviso "sem histórico"      |
     * | Futuro   | meta vigente, com aviso "previsto"                    |
     *
     * @param mes mês exibido, para a meta vigente; null usa a metaMensal.
     * @param creditoReceitas no mês atual, a soma de valorTributos das
     *   receitas do mês; no passado, o creditoReceitas do registro.
     */
    fun escolherDisponivel(
        tipo: TipoMes,
        classificacao: Classificacao,
        saldoAtual: Double?,
        saldoInicialFechamento: Double?,
        mes: MesRef? = null,
        creditoReceitas: Double = 0.0
    ): Disponivel {
        val meta = mes?.let { classificacao.metaVigente(it) } ?: classificacao.metaMensal
        return when (tipo) {
            TipoMes.ATUAL -> Disponivel(centavos((saldoAtual ?: meta) + creditoReceitas))
            TipoMes.PASSADO ->
                if (saldoInicialFechamento != null)
                    Disponivel(centavos(saldoInicialFechamento + creditoReceitas))
                else Disponivel(meta, AVISO_SEM_HISTORICO)
            TipoMes.FUTURO -> Disponivel(meta, AVISO_PREVISTO)
        }
    }

    private fun centavos(valor: Double) = Math.round(valor * 100) / 100.0

    /**
     * Monta a lista do painel a partir de TODAS as classificações (com
     * gasto zero quando não houver despesas no mês), mais um item
     * "Sem classificação" para despesas com classificação nula ou que não
     * existe mais — este só aparece quando há alguma.
     *
     * Ordem: estouradas primeiro, depois por nome.
     *
     * @param despesas despesas já filtradas para o mês/ciclo exibido.
     * @param mes mês exibido, para a meta vigente; null usa a metaMensal.
     * @param saldoDisponivel disponível de cada classificação no mês.
     */
    fun montarMetas(
        classificacoes: List<Classificacao>,
        despesas: List<Despesa>,
        mes: MesRef? = null,
        saldoDisponivel: (Classificacao) -> Disponivel
    ): List<MetaResumo> {
        val idsConhecidos = classificacoes.map { it.id }.toSet()
        val gastoPorId = despesas
            .filter { it.classificacaoId in idsConhecidos }
            .groupBy { it.classificacaoId }
            .mapValues { (_, lista) -> lista.sumOf { it.valor } }

        val metas = classificacoes.map { classificacao ->
            val disponivel = saldoDisponivel(classificacao)
            MetaResumo(
                classificacaoNome = classificacao.nome,
                metaMensal = mes?.let { classificacao.metaVigente(it) }
                    ?: classificacao.metaMensal,
                totalGasto = gastoPorId[classificacao.id] ?: 0.0,
                saldoDisponivel = disponivel.valor,
                classificacaoId = classificacao.id,
                avisoSaldo = disponivel.aviso,
                tipo = classificacao.tipoEfetivo,
                tipoDefinido = classificacao.tipo != null
            )
        }.toMutableList()

        val semClassificacao = despesas.filter { it.classificacaoId !in idsConhecidos }
        if (semClassificacao.isNotEmpty()) {
            metas += MetaResumo(
                classificacaoNome = SEM_CLASSIFICACAO,
                metaMensal = 0.0,
                totalGasto = semClassificacao.sumOf { it.valor },
                saldoDisponivel = 0.0,
                classificacaoId = null
            )
        }

        val collator = Collator.getInstance(Locale("pt", "BR")).apply {
            strength = Collator.PRIMARY
        }
        return metas.sortedWith(
            compareBy<MetaResumo> { !it.estourado }
                .thenComparator { a, b ->
                    collator.compare(a.classificacaoNome, b.classificacaoNome)
                }
        )
    }
}
