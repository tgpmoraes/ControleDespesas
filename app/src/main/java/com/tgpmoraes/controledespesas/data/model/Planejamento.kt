package com.tgpmoraes.controledespesas.data.model

/** Renda de uma pessoa, em valor conservador do mês, para planejar. */
data class RendaBase(
    val pessoa: String = "",
    val valorBaseBruto: Double = 0.0,
    /** De 0 a 100. */
    val percentualTributos: Double = 0.0
) {
    val valorBaseLiquido: Double
        get() = valorBaseBruto * (1 - percentualTributos / 100)

    val tributosEstimados: Double
        get() = valorBaseBruto * percentualTributos / 100
}

/** Documento configuracoes/planejamento. */
data class Planejamento(
    val rendas: List<RendaBase> = emptyList(),
    /** Classificação que recebe a provisão de tributos das receitas. */
    val classificacaoTributosId: String? = null,
    /** Mês "AAAA-MM" a partir do qual o ritmo e a reserva são contados. */
    val inicioControle: String? = null,
    /** Valor já guardado para cobrir meses fracos. */
    val reservaInicial: Double = 0.0
) {
    /** Soma das rendas base, já sem os tributos. */
    val baseLiquida: Double
        get() = rendas.sumOf { it.valorBaseLiquido }
}
