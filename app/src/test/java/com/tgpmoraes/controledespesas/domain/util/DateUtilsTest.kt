package com.tgpmoraes.controledespesas.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class DateUtilsTest {

    private val saoPaulo = ZoneId.of("America/Sao_Paulo")

    private fun meiaNoiteUtc(data: LocalDate) =
        data.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun local(millis: Long) =
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), saoPaulo)

    private fun converte(data: LocalDate) =
        DateUtils.dataDoSeletorParaMillisLocal(meiaNoiteUtc(data), saoPaulo)

    @Test
    fun diaEscolhidoNaoVoltaUmDia() {
        val data = LocalDate.of(2026, 12, 15)
        assertEquals(data.atStartOfDay(), local(converte(data)))
    }

    @Test
    fun primeiroDiaDoMesContinuaNoMesmoMes() {
        val data = LocalDate.of(2026, 12, 1)
        val resultado = local(converte(data))
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), resultado)
    }

    @Test
    fun ultimoDiaDoMesEDoAno() {
        assertEquals(
            LocalDateTime.of(2026, 11, 30, 0, 0),
            local(converte(LocalDate.of(2026, 11, 30)))
        )
        assertEquals(
            LocalDateTime.of(2026, 12, 31, 0, 0),
            local(converte(LocalDate.of(2026, 12, 31)))
        )
    }

    @Test
    fun primeiroDeJaneiroNaoCaiNoAnoAnterior() {
        assertEquals(
            LocalDateTime.of(2027, 1, 1, 0, 0),
            local(converte(LocalDate.of(2027, 1, 1)))
        )
    }

    @Test
    fun conversaoInversaParaOSeletor() {
        val data = LocalDate.of(2026, 3, 1)
        val millisLocal = data.atStartOfDay(saoPaulo).toInstant().toEpochMilli()
        assertEquals(
            meiaNoiteUtc(data),
            DateUtils.millisLocalParaDataDoSeletor(millisLocal, saoPaulo)
        )
    }

    @Test
    fun idaEVoltaPreservaAData() {
        for (data in listOf(
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 1, 31),
            LocalDate.of(2026, 2, 28),
            LocalDate.of(2028, 2, 29),
            LocalDate.of(2026, 12, 31)
        )) {
            val gravado = converte(data)
            assertEquals(
                meiaNoiteUtc(data),
                DateUtils.millisLocalParaDataDoSeletor(gravado, saoPaulo)
            )
        }
    }

    @Test
    fun diaSemMeiaNoiteNoHorarioDeVeraoAntigo() {
        // 04/11/2018: o horário de verão começou à 00:00 (pulou para 01:00).
        val data = LocalDate.of(2018, 11, 4)
        assertEquals(data, local(converte(data)).toLocalDate())
    }
}
