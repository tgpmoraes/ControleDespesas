package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.MetaResumo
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
     *
     * | Mês      | Disponível                                          |
     * |----------|-----------------------------------------------------|
     * | Atual    | conta_corrente.saldo; sem documento, metaMensal     |
     * | Passado  | saldoInicial do fechamento; sem registro, metaMensal|
     * |          | com aviso "sem histórico de saldo"                  |
     * | Futuro   | metaMensal, com aviso "previsto"                    |
     */
    fun escolherDisponivel(
        tipo: TipoMes,
        classificacao: Classificacao,
        saldoAtual: Double?,
        saldoInicialFechamento: Double?
    ): Disponivel = when (tipo) {
        TipoMes.ATUAL -> Disponivel(saldoAtual ?: classificacao.metaMensal)
        TipoMes.PASSADO ->
            if (saldoInicialFechamento != null) Disponivel(saldoInicialFechamento)
            else Disponivel(classificacao.metaMensal, AVISO_SEM_HISTORICO)
        TipoMes.FUTURO -> Disponivel(classificacao.metaMensal, AVISO_PREVISTO)
    }

    /**
     * Monta a lista do painel a partir de TODAS as classificações (com
     * gasto zero quando não houver despesas no mês), mais um item
     * "Sem classificação" para despesas com classificação nula ou que não
     * existe mais — este só aparece quando há alguma.
     *
     * Ordem: estouradas primeiro, depois por nome.
     *
     * @param despesas despesas já filtradas para o mês/ciclo exibido.
     * @param saldoDisponivel disponível de cada classificação no mês.
     */
    fun montarMetas(
        classificacoes: List<Classificacao>,
        despesas: List<Despesa>,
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
                metaMensal = classificacao.metaMensal,
                totalGasto = gastoPorId[classificacao.id] ?: 0.0,
                saldoDisponivel = disponivel.valor,
                classificacaoId = classificacao.id,
                avisoSaldo = disponivel.aviso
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
