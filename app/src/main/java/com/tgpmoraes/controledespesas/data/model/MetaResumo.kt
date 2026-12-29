package com.tgpmoraes.controledespesas.data.model

data class MetaResumo(
    val classificacaoNome: String,
    val metaMensal: Double,
    val totalGasto: Double,
    val saldoDisponivel: Double = metaMensal // fallback enquanto conta_corrente não existir
) {
    val percentual: Double
        get() = if (saldoDisponivel > 0)
            (totalGasto / saldoDisponivel)
        else 0.0
}