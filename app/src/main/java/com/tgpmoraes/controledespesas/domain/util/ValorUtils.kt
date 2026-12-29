package com.tgpmoraes.controledespesas.domain.util

import java.text.NumberFormat
import java.util.Locale

object ValorUtils {

    private val localeBr = Locale("pt", "BR")

    /** Formata como moeda brasileira: 1234.5 -> "R$ 1.234,50". */
    fun formatarMoeda(valor: Double): String {
        val formato = NumberFormat.getNumberInstance(localeBr).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return "R$ ${formato.format(valor)}"
    }
}
