package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import java.text.Collator
import java.util.Locale

/** Regras do painel de metas, sem dependência de Firestore ou de tela. */
object PainelMetas {

    const val SEM_CLASSIFICACAO = "Sem classificação"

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
        saldoDisponivel: (Classificacao) -> Double
    ): List<MetaResumo> {
        val idsConhecidos = classificacoes.map { it.id }.toSet()
        val gastoPorId = despesas
            .filter { it.classificacaoId in idsConhecidos }
            .groupBy { it.classificacaoId }
            .mapValues { (_, lista) -> lista.sumOf { it.valor } }

        val metas = classificacoes.map { classificacao ->
            MetaResumo(
                classificacaoNome = classificacao.nome,
                metaMensal = classificacao.metaMensal,
                totalGasto = gastoPorId[classificacao.id] ?: 0.0,
                saldoDisponivel = saldoDisponivel(classificacao),
                classificacaoId = classificacao.id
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
