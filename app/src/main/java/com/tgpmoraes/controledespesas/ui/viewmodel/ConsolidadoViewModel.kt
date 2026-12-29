package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.FonteResumo
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale


class ConsolidadoViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _despesas = MutableStateFlow<List<Despesa>>(emptyList())
    val despesas: StateFlow<List<Despesa>> = _despesas

    private val _fontes = mutableListOf<Fonte>()

    // fonteId -> (diaFimCicloMesAtual, diaInicioCicloMesAnterior), para
    // exibir a descrição do ciclo com os dias que valeram naquele mês
    private val _ciclosPorFonte = mutableMapOf<String, Pair<Int, Int>>()

    private fun gerarDescricaoCiclo(
        ano: Int,
        mes: Int,
        diaFimCiclo: Int,
        diaInicioCicloAnterior: Int
    ): String {

        val anoAnterior = if (mes == 1) ano - 1 else ano
        val mesAnterior = if (mes == 1) 12 else mes - 1

        val inicio = Calendar.getInstance().apply {
            set(anoAnterior, mesAnterior - 1, diaInicioCicloAnterior)
        }

        val fim = Calendar.getInstance().apply {
            set(ano, mes - 1, diaFimCiclo)
            add(Calendar.DAY_OF_MONTH, -1)
        }

        val formato = SimpleDateFormat("dd/MM", Locale.getDefault())

        return "${formato.format(inicio.time)} - ${formato.format(fim.time)}"
    }

    fun carregarConsolidado(ano: Int, mes: Int) {

        repository.buscarFontes { listaFontes ->

            _fontes.clear()
            _fontes.addAll(listaFontes)
            _ciclosPorFonte.clear()

            if (_fontes.isEmpty()) {
                _despesas.value = emptyList()
                return@buscarFontes
            }

            val todasDespesas = mutableListOf<Despesa>()
            var fontesProcessadas = 0

            fun processarPeriodo(fonte: Fonte, inicio: Long, fim: Long) {
                repository.buscarDespesasDoPeriodo(
                    inicio,
                    fim,
                    null
                ) { despesasPeriodo ->

                    val filtradas = despesasPeriodo.filter {
                        it.fonteId == fonte.id
                    }

                    todasDespesas.addAll(filtradas)

                    fontesProcessadas++

                    if (fontesProcessadas == _fontes.size) {
                        _despesas.value = todasDespesas
                    }
                }
            }

            for (fonte in _fontes) {

                if (fonte.diaInicioCiclo == null) {

                    // ✅ Débito → mês calendário
                    val (inicio, fim) = DateUtils.periodoMes(ano, mes)
                    processarPeriodo(fonte, inicio, fim)

                } else {

                    // ✅ Cartão → ciclo com base no histórico por mês
                    cicloFonteRepository.buscarPeriodoCiclo(fonte, ano, mes) { periodo ->
                        _ciclosPorFonte[fonte.id] =
                            periodo.diaFimCiclo to periodo.diaInicioCicloAnterior
                        processarPeriodo(fonte, periodo.inicio, periodo.fim)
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

                val ciclo = _ciclosPorFonte[fonteId]?.let { (diaFim, diaInicioAnterior) ->
                    gerarDescricaoCiclo(ano, mes, diaFim, diaInicioAnterior)
                }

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
