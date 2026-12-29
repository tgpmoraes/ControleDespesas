package com.tgpmoraes.controledespesas.domain.util

import com.tgpmoraes.controledespesas.domain.ciclos.CiclosCartao
import java.time.Instant
import java.time.LocalDate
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
     * mudou de um mês para o outro (ver CiclosCartao). Dias 29 a 31 viram
     * o último dia do mês nos meses mais curtos, em vez de transbordar.
     */
    fun calcularPeriodoCiclo(
        diaFimCiclo: Int,
        diaInicioCicloAnterior: Int,
        ano: Int,
        mes: Int, // 1..12
        fuso: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val fatura = CiclosCartao.fatura(MesRef(ano, mes), diaFimCiclo, diaInicioCicloAnterior)
        return inicioDoDia(fatura.inicio, fuso) to inicioDoDia(fatura.fimExclusivo, fuso)
    }

    /** Meia-noite local de [data], em millis. */
    fun inicioDoDia(data: LocalDate, fuso: ZoneId = ZoneId.systemDefault()): Long =
        data.atStartOfDay(fuso).toInstant().toEpochMilli()

    /** Data local de um instante gravado em millis. */
    fun dataLocal(millis: Long, fuso: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(millis).atZone(fuso).toLocalDate()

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
