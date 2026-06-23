package com.tgpmoraes.controledespesas.ui.viewmodel

import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.FonteResumo
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale


class ConsolidadoViewModel : ViewModel() {

    private val repository = DespesaRepository()

    private fun gerarDescricaoCiclo(
        ano: Int,
        mes: Int,
        diaInicio: Int
    ): String {

        val inicio = Calendar.getInstance().apply {
            set(ano, mes - 2, diaInicio)
        }

        val fim = Calendar.getInstance().apply {
            set(ano, mes - 1, diaInicio)
            add(Calendar.DAY_OF_MONTH, -1)
        }

        val formato = SimpleDateFormat("dd/MM", Locale.getDefault())

        return "${formato.format(inicio.time)} - ${formato.format(fim.time)}"
    }

    private fun calcularPeriodo(
        ano: Int,
        mes: Int, // 1..12
        diaInicioCiclo: Int?
    ): Pair<Long, Long> {

        val inicio = Calendar.getInstance()
        val fim = Calendar.getInstance()

        if (diaInicioCiclo == null) {

            // ✅ Débito → mês calendário
            inicio.set(ano, mes - 1, 1, 0, 0, 0)
            inicio.set(Calendar.MILLISECOND, 0)

            fim.time = inicio.time
            fim.add(Calendar.MONTH, 1)

        } else {

            // ✅ Cartão → ciclo correto

            // Fim = diaInicio do mês selecionado
            fim.set(ano, mes - 1, diaInicioCiclo, 0, 0, 0)
            fim.set(Calendar.MILLISECOND, 0)

            // Inicio = 1 mês antes do fim
            inicio.time = fim.time
            inicio.add(Calendar.MONTH, -1)
        }

        return Pair(inicio.timeInMillis, fim.timeInMillis)
    }

    private val _despesas = MutableStateFlow<List<Despesa>>(emptyList())
    val despesas: StateFlow<List<Despesa>> = _despesas

    private val _fontes = mutableListOf<Fonte>()

    fun carregarConsolidado(ano: Int, mes: Int) {

        repository.buscarFontes { listaFontes ->

            _fontes.clear()
            _fontes.addAll(listaFontes)

            val todasDespesas = mutableListOf<Despesa>()
            var fontesProcessadas = 0

            for (fonte in _fontes) {

                val (inicio, fim) = calcularPeriodo(
                    ano,
                    mes,
                    fonte.diaInicioCiclo
                )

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

                val ciclo = fonte?.diaInicioCiclo?.let {
                    gerarDescricaoCiclo(ano, mes, it)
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


