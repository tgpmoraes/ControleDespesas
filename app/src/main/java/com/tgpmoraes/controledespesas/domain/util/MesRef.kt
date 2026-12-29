package com.tgpmoraes.controledespesas.domain.util

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Um mês do calendário, com mês de 1 a 12. */
data class MesRef(val ano: Int, val mes: Int) : Comparable<MesRef> {

    init {
        require(mes in 1..12) { "Mês inválido: $mes" }
    }

    private val indice: Int get() = ano * 12 + (mes - 1)

    fun mais(meses: Int): MesRef {
        val i = indice + meses
        return MesRef(Math.floorDiv(i, 12), Math.floorMod(i, 12) + 1)
    }

    fun seguinte() = mais(1)
    fun anterior() = mais(-1)

    /** Meses de [outro] até este (positivo se este é posterior). */
    fun mesesDesde(outro: MesRef): Int = indice - outro.indice

    val diasNoMes: Int get() = YearMonth.of(ano, mes).lengthOfMonth()

    override fun compareTo(other: MesRef): Int = indice.compareTo(other.indice)

    /** Formato gravado no Firestore: "AAAA-MM". */
    fun formatar(): String = "%04d-%02d".format(ano, mes)

    /** Nome do mês: "dezembro". */
    fun nomeDoMes(): String = java.time.Month.of(mes)
        .getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale("pt", "BR"))

    /** Formato de exibição: "MM/AAAA". */
    fun rotulo(): String = "%02d/%04d".format(mes, ano)

    companion object {
        private val formato = Regex("""^(\d{4})-(0[1-9]|1[0-2])$""")

        /** Lê "AAAA-MM"; devolve null se o texto for inválido. */
        fun ler(texto: String?): MesRef? {
            val m = formato.matchEntire(texto?.trim() ?: return null) ?: return null
            return MesRef(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }

        /** Lê o que foi digitado: "AAAA-MM" ou "MM/AAAA". */
        fun lerDigitado(texto: String): MesRef? {
            val limpo = texto.trim()
            ler(limpo)?.let { return it }
            val m = Regex("""^(\d{1,2})/(\d{4})$""").matchEntire(limpo) ?: return null
            val mes = m.groupValues[1].toInt()
            return if (mes in 1..12) MesRef(m.groupValues[2].toInt(), mes) else null
        }

        fun de(data: LocalDate) = MesRef(data.year, data.monthValue)

        fun deMillis(millis: Long, fuso: ZoneId = ZoneId.systemDefault()) =
            de(Instant.ofEpochMilli(millis).atZone(fuso).toLocalDate())
    }
}
