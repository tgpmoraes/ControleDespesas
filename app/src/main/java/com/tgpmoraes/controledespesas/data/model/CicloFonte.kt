package com.tgpmoraes.controledespesas.data.model

/**
 * Histórico do dia de início de ciclo de uma fonte (cartão), por mês.
 *
 * Antes, o dia de início de ciclo ficava só em Fonte.diaInicioCiclo: ao
 * mudar esse valor, todo o histórico de despesas era recalculado com o
 * novo dia. Aqui cada mês tem sua própria linha, então alterar o dia hoje
 * não afeta o cálculo de meses já fechados.
 */
data class CicloFonte(
    val id: String = "",
    val fonteId: String = "",
    val ano: Int = 0,
    val mes: Int = 0, // 1..12
    val diaInicioCiclo: Int = 1
)
