package com.tgpmoraes.controledespesas.data.model

import kotlin.math.roundToLong

/**
 * Resumo de uma classificação no painel do mês.
 *
 * Convenção do saldo: [saldoDisponivel] é o valor disponível para o mês
 * exibido, já com a meta desse mês incluída (no mês em aberto, é o
 * conta_corrente.saldo). Por isso o estouro é medido comparando
 * [totalGasto] diretamente com [saldoDisponivel], e não com [metaMensal].
 */
data class MetaResumo(
    val classificacaoNome: String,
    val metaMensal: Double,
    val totalGasto: Double,
    val saldoDisponivel: Double = metaMensal, // fallback enquanto conta_corrente não existir
    /** Null no item "Sem classificação". */
    val classificacaoId: String? = null,
    /** Aviso sobre a origem do disponível (ex.: "previsto"), ou null. */
    val avisoSaldo: String? = null,
    /** Tipo usado no cálculo ("a definir" conta como variável). */
    val tipo: TipoClassificacao = TipoClassificacao.VARIAVEL,
    /** False quando a classificação ainda não tem tipo gravado. */
    val tipoDefinido: Boolean = false
) {
    /** Quanto ainda pode ser gasto (negativo = estourado), arredondado em centavos. */
    val restante: Double
        get() = ((saldoDisponivel - totalGasto) * 100).roundToLong() / 100.0

    val estourado: Boolean
        get() = restante < 0

    /**
     * Saldo reservado de uma provisão (o que sobra do disponível depois
     * dos pagamentos do mês). É o mesmo valor de [restante].
     */
    val reservado: Double
        get() = restante

    /**
     * Ressarcível: quanto falta receber (gasto ainda não devolvido, somado
     * ao que vem de meses anteriores). Zero quando está quitado.
     */
    val aReceber: Double
        get() = if (restante < 0) -restante else 0.0

    /**
     * Fração gasta do disponível (1.0 = 100%). Null quando o disponível é
     * zero ou negativo, caso em que o percentual não tem significado.
     */
    val percentual: Double?
        get() = if (saldoDisponivel > 0) totalGasto / saldoDisponivel else null

    /** Preenchimento da barra de progresso, entre 0 e 1. */
    val progresso: Float
        get() = when {
            estourado -> 1f
            else -> (percentual ?: 0.0).coerceIn(0.0, 1.0).toFloat()
        }
}
