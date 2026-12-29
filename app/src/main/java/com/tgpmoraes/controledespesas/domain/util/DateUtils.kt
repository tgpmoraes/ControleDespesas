package com.tgpmoraes.controledespesas.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Calendar

object DateUtils {

    /**
     * O DatePicker do Material 3 trabalha com meia-noite em UTC. Ler esse
     * instante no fuso local (UTC-3) cairia às 21h do dia anterior; por
     * isso a data é lida em UTC e convertida para o início do mesmo dia
     * no fuso local, que é como as despesas são gravadas.
     */
    fun dataDoSeletorParaMillisLocal(
        millisUtc: Long,
        fuso: ZoneId = ZoneId.systemDefault()
    ): Long = Instant.ofEpochMilli(millisUtc)
        .atZone(ZoneOffset.UTC)
        .toLocalDate()
        .atStartOfDay(fuso)
        .toInstant()
        .toEpochMilli()

    /** Conversão inversa, para o initialSelectedDateMillis do DatePicker. */
    fun millisLocalParaDataDoSeletor(
        millisLocal: Long,
        fuso: ZoneId = ZoneId.systemDefault()
    ): Long = Instant.ofEpochMilli(millisLocal)
        .atZone(fuso)
        .toLocalDate()
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()

    /**
     * Período de um ciclo de cartão usando dois dias diferentes:
     * - diaFimCiclo: dia do MÊS ATUAL que fecha o ciclo (define o "fim");
     * - diaInicioCicloAnterior: dia do MÊS ANTERIOR que abriu o ciclo
     *   (define o "início").
     *
     * Os dois dias podem ser diferentes quando o diaInicioCiclo do cartão
     * mudou de um mês para o outro — por isso não fazem mais parte de um
     * único valor fixo, e sim de um histórico por mês (ver CicloFonteRepository).
     */
    fun calcularPeriodoCiclo(
        diaFimCiclo: Int,
        diaInicioCicloAnterior: Int,
        ano: Int,
        mes: Int // 1..12
    ): Pair<Long, Long> {

        val fim = Calendar.getInstance().apply {
            set(Calendar.YEAR, ano)
            set(Calendar.MONTH, mes - 1) // Calendar é 0-based
            set(Calendar.DAY_OF_MONTH, diaFimCiclo)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val inicio = Calendar.getInstance().apply {
            timeInMillis = fim.timeInMillis
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, diaInicioCicloAnterior)
        }

        return Pair(inicio.timeInMillis, fim.timeInMillis)
    }


    fun periodoMes(ano: Int, mes: Int): Pair<Long, Long> {
        val inicio = Calendar.getInstance()
        val fim = Calendar.getInstance()

        inicio.set(ano, mes - 1, 1, 0, 0, 0)
        inicio.set(Calendar.MILLISECOND, 0)

        fim.timeInMillis = inicio.timeInMillis
        fim.add(Calendar.MONTH, 1)

        return Pair(inicio.timeInMillis, fim.timeInMillis)
    }
}
