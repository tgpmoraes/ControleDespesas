package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.FonteResumo
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.domain.ciclos.Fatura
import com.tgpmoraes.controledespesas.domain.ciclos.PeriodosDoMes
import com.tgpmoraes.controledespesas.domain.util.MesRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.format.DateTimeFormatter


class ConsolidadoViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _despesas = MutableStateFlow<List<Despesa>>(emptyList())
    val despesas: StateFlow<List<Despesa>> = _despesas

    private val _fontes = mutableListOf<Fonte>()

    // fonteId -> fatura do mês, para exibir o período que valeu naquele mês
    private val _faturasPorFonte = mutableMapOf<String, Fatura>()

    private val formatoDia = DateTimeFormatter.ofPattern("dd/MM")

    private fun gerarDescricaoCiclo(fatura: Fatura): String =
        "${fatura.inicio.format(formatoDia)} - ${fatura.ultimoDia.format(formatoDia)}"

    fun carregarConsolidado(ano: Int, mes: Int) {

        repository.buscarFontes { listaFontes ->

            // Sem gravar em ciclosFonte: a fatura é calculada em memória.
            cicloFonteRepository.carregarHistorico { historico ->

                _fontes.clear()
                _fontes.addAll(listaFontes)
                _faturasPorFonte.clear()

                if (_fontes.isEmpty()) {
                    _despesas.value = emptyList()
                    return@carregarHistorico
                }

                val mesRef = MesRef(ano, mes)
                val periodos = PeriodosDoMes.calcular(_fontes, historico, mesRef)
                for (fonte in _fontes) {
                    historico.fatura(fonte, mesRef)?.let { _faturasPorFonte[fonte.id] = it }
                }

                repository.buscarDespesasDoPeriodo(
                    periodos.inicioBusca,
                    periodos.fimBusca,
                    null
                ) { despesasPeriodo ->
                    val idsFontes = _fontes.map { it.id }.toSet()
                    _despesas.value = despesasPeriodo.filter {
                        it.fonteId in idsFontes && periodos.contem(it)
                    }
                }
            }
        }
    }

    fun calcularTotalMes(): Double {
        return _despesas.value.sumOf { it.valor }
    }

    fun calcularConsolidadoPorFonte(
        ano: Int,
        mes: Int
    ): List<FonteResumo> {

        return _despesas.value
            .groupBy { it.fonteId }
            .map { (fonteId, lista) ->

                val fonte = _fontes.find { it.id == fonteId }

                val ciclo = _faturasPorFonte[fonteId]?.let { gerarDescricaoCiclo(it) }

                FonteResumo(
                    fonteId = fonteId,
                    nomeFonte = fonte?.nome ?: "Sem fonte",
                    total = lista.sumOf { it.valor },
                    cicloDescricao = ciclo
                )
            }
            .sortedByDescending { it.total }
    }

}
