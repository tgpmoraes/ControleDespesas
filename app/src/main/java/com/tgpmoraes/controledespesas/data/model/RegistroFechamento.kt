package com.tgpmoraes.controledespesas.data.model

/**
 * Documento de "fechamentos" (gravado só pelas Cloud Functions). Veja a
 * convenção do saldo em functions/src/fechamento.ts:
 * saldoFinal = saldoInicial - gasto + creditoReceitas + metaCreditada,
 * em que metaCreditada é a meta do mês seguinte e creditoReceitas soma os
 * tributos das receitas e os ressarcimentos do mês.
 */
data class RegistroFechamento(
    val classificacaoId: String = "",
    val ano: Int = 0,
    val mes: Int = 0,
    val saldoInicial: Double = 0.0,
    val gasto: Double = 0.0,
    val metaCreditada: Double = 0.0,
    /** Ausente nos registros antigos: vale 0. */
    val creditoReceitas: Double = 0.0,
    val saldoFinal: Double = 0.0
)
