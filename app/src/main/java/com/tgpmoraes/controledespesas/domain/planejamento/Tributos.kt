package com.tgpmoraes.controledespesas.domain.planejamento

import java.math.BigDecimal
import java.math.RoundingMode

/** Separação dos tributos de uma receita. */
data class SeparacaoTributos(val valorTributos: Double, val valorLiquido: Double)

object Tributos {

    /**
     * Valor dos tributos de uma receita, arredondado em centavos (meio
     * para cima), e o líquido que sobra. O percentual vai de 0 a 100.
     */
    fun separar(valorBruto: Double, percentual: Double): SeparacaoTributos {
        val bruto = BigDecimal.valueOf(valorBruto)
        val tributos = bruto
            .multiply(BigDecimal.valueOf(percentual))
            .divide(BigDecimal(100))
            .setScale(2, RoundingMode.HALF_UP)
        return SeparacaoTributos(
            valorTributos = tributos.toDouble(),
            valorLiquido = bruto.subtract(tributos).setScale(2, RoundingMode.HALF_UP).toDouble()
        )
    }
}
