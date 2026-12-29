package com.tgpmoraes.controledespesas.domain.ciclos

import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.LocalDate
import kotlin.math.min

/**
 * Fatura de um cartão: de [inicio] (inclusive) a [fimExclusivo].
 * O [mes] é o mês de referência da fatura (o mês em que ela fecha).
 */
data class Fatura(
    val mes: MesRef,
    val inicio: LocalDate,
    val fimExclusivo: LocalDate
) {
    val ultimoDia: LocalDate get() = fimExclusivo.minusDays(1)

    fun contem(data: LocalDate) = !data.isBefore(inicio) && data.isBefore(fimExclusivo)
}

enum class AlcanceMudanca {
    /** Altera só M; os meses seguintes mantêm o dia que valia. */
    SO_ESTE_MES,

    /** Altera M, os meses posteriores já gravados e o dia da fonte. */
    DESTE_MES_EM_DIANTE
}

/** Gravações para mudar o dia de uma fonte, a fazer em um único lote. */
data class MudancaCiclo(
    /** Documentos de ciclosFonte a gravar (mês -> diaInicioCiclo). */
    val ciclos: Map<MesRef, Int>,
    /** Novo fontes.diaInicioCiclo, ou null para não alterar. */
    val novoDiaFonte: Int?
)

/**
 * Regras do ciclo dos cartões, sem Firestore.
 *
 * O diaInicioCiclo do mês M (documento em "ciclosFonte") é o primeiro dia
 * da fatura seguinte: encerra a fatura de M no dia anterior e abre a de
 * M+1. Assim, a fatura de M vai do dia de M-1 (no mês M-1) até o dia
 * anterior ao dia de M (no mês M), e mudar o dia de M altera as faturas
 * de M e de M+1.
 *
 * Mesmas regras de functions/src/fechamento.ts (diaCicloVigente e
 * calcularPeriodoCiclo); os testes dos dois lados usam os mesmos casos.
 */
object CiclosCartao {

    /** Quantos meses antes de M a mudança "deste mês em diante" protege. */
    const val MESES_PROTEGIDOS = 12

    /**
     * Dia que vale em [mes], sem gravar nada: o documento do próprio mês;
     * sem ele, o último documento anterior; sem nenhum, o dia da fonte.
     */
    fun diaVigente(historico: Map<MesRef, Int>, diaFonte: Int, mes: MesRef): Int =
        historico[mes]
            ?: historico.filterKeys { it < mes }.maxByOrNull { it.key }?.value
            ?: diaFonte

    /** Dia [dia] em [mes]; 29, 30 e 31 viram o último dia nos meses curtos. */
    fun dataNoMes(mes: MesRef, dia: Int): LocalDate =
        LocalDate.of(mes.ano, mes.mes, min(dia.coerceAtLeast(1), mes.diasNoMes))

    /** Fatura de [mes] a partir do dia de M ([diaFim]) e do de M-1 ([diaInicio]). */
    fun fatura(mes: MesRef, diaFim: Int, diaInicio: Int): Fatura =
        Fatura(mes, dataNoMes(mes.anterior(), diaInicio), dataNoMes(mes, diaFim))

    fun fatura(historico: Map<MesRef, Int>, diaFonte: Int, mes: MesRef): Fatura = fatura(
        mes,
        diaFim = diaVigente(historico, diaFonte, mes),
        diaInicio = diaVigente(historico, diaFonte, mes.anterior())
    )

    /** Mês da fatura em que cai uma compra feita em [data]. */
    fun mesDaFatura(historico: Map<MesRef, Int>, diaFonte: Int, data: LocalDate): MesRef {
        val civil = MesRef.de(data)
        return listOf(civil, civil.seguinte(), civil.anterior())
            .firstOrNull { fatura(historico, diaFonte, it).contem(data) }
            ?: civil
    }

    /**
     * Gravações para mudar o dia do mês [mes] para [novoDia].
     *
     * - Só este mês: grava M. Se M+1 não tiver documento, grava antes o
     *   dia que valia nele, porque sem isso ele herdaria o dia novo.
     * - Deste mês em diante: grava M e os documentos posteriores que já
     *   existirem e troca o dia da fonte. Se M-1 não tiver documento, grava
     *   nele o dia antigo, para que a troca da fonte não o altere. Faz o
     *   mesmo nos 12 meses anteriores que ainda dependem do dia da fonte
     *   (sem nenhum documento antes deles).
     */
    fun planejarMudanca(
        historico: Map<MesRef, Int>,
        diaFonte: Int,
        mes: MesRef,
        novoDia: Int,
        alcance: AlcanceMudanca
    ): MudancaCiclo {
        require(novoDia in 1..31) { "Dia inválido: $novoDia" }
        val ciclos = linkedMapOf<MesRef, Int>()

        when (alcance) {
            AlcanceMudanca.SO_ESTE_MES -> {
                val seguinte = mes.seguinte()
                if (seguinte !in historico) {
                    ciclos[seguinte] = diaVigente(historico, diaFonte, seguinte)
                }
                ciclos[mes] = novoDia
                return MudancaCiclo(ciclos, novoDiaFonte = null)
            }
            AlcanceMudanca.DESTE_MES_EM_DIANTE -> {
                val anterior = mes.anterior()
                if (anterior !in historico) {
                    ciclos[anterior] = diaVigente(historico, diaFonte, anterior)
                }
                // Meses anteriores sem nenhum documento antes deles usam o dia
                // da fonte e mudariam junto com ela: grava o dia antigo nos
                // últimos MESES_PROTEGIDOS meses nessa situação.
                for (k in MESES_PROTEGIDOS downTo 2) {
                    val passado = mes.mais(-k)
                    if (historico.keys.none { it <= passado }) ciclos[passado] = diaFonte
                }
                ciclos[mes] = novoDia
                historico.keys.filter { it > mes }.sorted().forEach { ciclos[it] = novoDia }
                return MudancaCiclo(ciclos, novoDiaFonte = novoDia)
            }
        }
    }

    /** Histórico e dia da fonte depois de aplicar [mudanca] (para a prévia). */
    fun aplicar(
        historico: Map<MesRef, Int>,
        diaFonte: Int,
        mudanca: MudancaCiclo
    ): Pair<Map<MesRef, Int>, Int> =
        (historico + mudanca.ciclos) to (mudanca.novoDiaFonte ?: diaFonte)
}
