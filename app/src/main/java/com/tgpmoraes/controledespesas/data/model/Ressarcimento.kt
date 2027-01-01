package com.tgpmoraes.controledespesas.data.model

/**
 * Valor devolvido a uma classificação do tipo ressarcível. Pertence ao mês
 * civil da [data] e entra no fechamento desse mês junto com o crédito das
 * receitas (campo creditoReceitas de "fechamentos").
 */
data class Ressarcimento(
    val id: String = "",
    val classificacaoId: String = "",
    val descricao: String = "",
    val valor: Double = 0.0,
    /** Epoch ms, meia-noite local. */
    val data: Long = 0L,
    val criadoEm: Long = 0L
)
