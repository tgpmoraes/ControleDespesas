package com.tgpmoraes.controledespesas.domain.metas

import com.tgpmoraes.controledespesas.data.model.Despesa
import org.junit.Assert.assertEquals
import org.junit.Test

class FiltroClassificacaoTest {

    private val existentes = setOf("m", "l")
    private val despesas = listOf(
        Despesa(id = "1", classificacaoId = "m"),
        Despesa(id = "2", classificacaoId = null),
        Despesa(id = "3", classificacaoId = "removida"),
        Despesa(id = "4", classificacaoId = "l")
    )

    private fun ids(filtro: FiltroClassificacao) =
        despesas.filter { filtro.aceita(it, existentes) }.map { it.id }

    @Test
    fun semClassificacaoListaNulasEInexistentes() {
        assertEquals(listOf("2", "3"), ids(FiltroClassificacao.SemClassificacao))
    }

    @Test
    fun porIdETodas() {
        assertEquals(listOf("1"), ids(FiltroClassificacao.Classificacao("m")))
        assertEquals(listOf("1", "2", "3", "4"), ids(FiltroClassificacao.Todas))
    }
}
