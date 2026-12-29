package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Despesa

/** Filtro da lista de despesas aberta a partir do painel. */
sealed interface FiltroClassificacao {

    fun aceita(despesa: Despesa, idsExistentes: Set<String>): Boolean

    data object Todas : FiltroClassificacao {
        override fun aceita(despesa: Despesa, idsExistentes: Set<String>) = true
    }

    data class Classificacao(val id: String) : FiltroClassificacao {
        override fun aceita(despesa: Despesa, idsExistentes: Set<String>) = despesa.classificacaoId == id
    }

    /** Sem classificação ou com classificação que não existe mais. */
    data object SemClassificacao : FiltroClassificacao {
        override fun aceita(despesa: Despesa, idsExistentes: Set<String>) =
            despesa.classificacaoId !in idsExistentes
    }
}
