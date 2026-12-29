package com.tgpmoraes.controledespesas.domain.ciclos

import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.ZoneId

/**
 * Histórico de ciclosFonte em memória: fonteId -> (mês -> dia).
 * Só leitura: consultar não cria documentos.
 */
data class HistoricoCiclos(val porFonte: Map<String, Map<MesRef, Int>> = emptyMap()) {

    fun daFonte(fonteId: String): Map<MesRef, Int> = porFonte[fonteId].orEmpty()

    /** Fatura de um cartão em [mes]; null para fontes de débito. */
    fun fatura(fonte: Fonte, mes: MesRef): Fatura? {
        val diaFonte = fonte.diaInicioCiclo ?: return null
        return CiclosCartao.fatura(daFonte(fonte.id), diaFonte, mes)
    }
}

/**
 * Períodos do mês exibido: o mês civil para débito (ou fonte
 * desconhecida) e a fatura de cada cartão, em millis no [fuso].
 */
class PeriodosDoMes(
    val inicioMes: Long,
    val fimMes: Long,
    val porFonte: Map<String, Pair<Long, Long>>,
    private val fontes: List<Fonte>
) {
    /** Intervalo único que cobre todos os períodos, para uma só consulta. */
    val inicioBusca: Long = (porFonte.values.map { it.first } + inicioMes).min()
    val fimBusca: Long = (porFonte.values.map { it.second } + fimMes).max()

    fun contem(despesa: Despesa): Boolean {
        val fonte = fontes.find { it.id == despesa.fonteId }
        val (inicio, fim) =
            if (fonte?.diaInicioCiclo != null) porFonte[fonte.id] ?: return false
            else inicioMes to fimMes
        return despesa.data >= inicio && despesa.data < fim
    }

    companion object {
        fun calcular(
            fontes: List<Fonte>,
            historico: HistoricoCiclos,
            mes: MesRef,
            fuso: ZoneId = ZoneId.systemDefault()
        ): PeriodosDoMes {
            val (inicioMes, fimMes) = DateUtils.periodoMes(mes.ano, mes.mes)
            val porFonte = fontes.mapNotNull { fonte ->
                val fatura = historico.fatura(fonte, mes) ?: return@mapNotNull null
                fonte.id to (DateUtils.inicioDoDia(fatura.inicio, fuso) to
                    DateUtils.inicioDoDia(fatura.fimExclusivo, fuso))
            }.toMap()
            return PeriodosDoMes(inicioMes, fimMes, porFonte, fontes)
        }
    }
}
