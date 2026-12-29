package com.tgpmoraes.controledespesas.data.model

/**
 * Receita recebida (bruta). O percentual e o valor dos tributos ficam
 * gravados em cada receita, para que mudar o padrão da pessoa depois não
 * altere o passado. A receita pertence ao mês civil da [data].
 */
data class Receita(
    val id: String = "",
    val descricao: String = "",
    val pessoa: String = "",
    val valorBruto: Double = 0.0,
    /** Epoch ms, meia-noite local. */
    val data: Long = 0L,
    /** De 0 a 100. */
    val percentualTributos: Double = 0.0,
    /** Em reais, arredondado em centavos. */
    val valorTributos: Double = 0.0,
    /** Classificação que recebe a provisão; null se não houver tributos. */
    val classificacaoTributosId: String? = null,
    val criadaEm: Long = 0L
) {
    val valorLiquido: Double
        get() = Math.round((valorBruto - valorTributos) * 100) / 100.0
}
