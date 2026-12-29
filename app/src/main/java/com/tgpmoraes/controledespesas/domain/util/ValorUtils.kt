package com.tgpmoraes.controledespesas.domain.util

import java.text.NumberFormat
import java.util.Locale

object ValorUtils {

    private val localeBr = Locale("pt", "BR")

    // Com vírgula decimal: "1234,56", "1.234,56", "10,5", "10".
    private val comVirgula = Regex("""^(\d+|\d{1,3}(\.\d{3})+)(,\d{1,2})?$""")

    // Sem vírgula: ponto seguido de exatamente 3 dígitos é milhar ("1.234",
    // "1.234.567"); caso contrário o ponto é decimal ("10.50", "10.5").
    private val milharComPonto = Regex("""^\d{1,3}(\.\d{3})+$""")
    private val decimalComPonto = Regex("""^\d+(\.\d{1,2})?$""")

    /** Formata como moeda brasileira: 1234.5 -> "R$ 1.234,50". */
    fun formatarMoeda(valor: Double): String = "R$ ${formatarValor(valor)}"

    /** Formato brasileiro com 2 casas, sem símbolo: 1234.5 -> "1.234,50". */
    fun formatarValor(valor: Double): String {
        val formato = NumberFormat.getNumberInstance(localeBr).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return formato.format(valor)
    }

    /**
     * Lê um valor digitado. Aceita "10,50", "10.50", "1.234,56", "1234,56"
     * e "1.234" (= 1234). Devolve null se o texto for inválido, vazio ou
     * o valor for menor ou igual a zero.
     */
    fun lerValor(texto: String): Double? {
        val limpo = texto.trim().removePrefix("R$").trim()
        if (limpo.isEmpty()) return null

        val normalizado = when {
            comVirgula.matches(limpo) -> limpo.replace(".", "").replace(',', '.')
            milharComPonto.matches(limpo) -> limpo.replace(".", "")
            decimalComPonto.matches(limpo) -> limpo
            else -> return null
        }

        return normalizado.toBigDecimal().toDouble().takeIf { it > 0 }
    }

    private val zero = Regex("""^0+([.,]0{1,2})?$""")

    /** Como [lerValor], mas aceita zero ("0", "0,00"). Para metas e reservas. */
    fun lerValorOuZero(texto: String): Double? {
        val limpo = texto.trim().removePrefix("R$").trim()
        return if (zero.matches(limpo)) 0.0 else lerValor(limpo)
    }

    /** Percentual de 0 a 100, com vírgula ou ponto ("15", "15,5"). */
    fun lerPercentual(texto: String): Double? {
        val limpo = texto.trim().removeSuffix("%").trim().replace(',', '.')
        if (!Regex("""^\d{1,3}(\.\d{1,2})?$""").matches(limpo)) return null
        return limpo.toBigDecimal().toDouble().takeIf { it in 0.0..100.0 }
    }

    /** Percentual para exibir: 15.0 -> "15", 15.5 -> "15,5". */
    fun formatarPercentual(valor: Double): String =
        if (valor == Math.floor(valor)) valor.toLong().toString()
        else valor.toString().replace('.', ',')
}
