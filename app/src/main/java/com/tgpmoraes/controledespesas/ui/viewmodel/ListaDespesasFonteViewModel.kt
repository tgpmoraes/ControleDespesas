package com.tgpmoraes.controledespesas.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.data.repository.FonteRepository
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class ListaDespesasFonteViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val fonteRepository = FonteRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _despesas = MutableStateFlow<List<Despesa>>(emptyList())
    val despesas: StateFlow<List<Despesa>> = _despesas

    fun carregarDespesas(
        ano: Int,
        mes: Int,
        fonteId: String?
    ) {

        Log.d("DEBUG_LISTA_FONTE", "Carregando despesas...")
        Log.d("DEBUG_LISTA_FONTE", "FonteId recebida: $fonteId")

        fonteRepository.buscarFontePorId(fonteId) { fonte ->

            Log.d("DEBUG_LISTA_FONTE", "Fonte encontrada: ${fonte?.nome}")
            Log.d("DEBUG_LISTA_FONTE", "DiaInicioCiclo: ${fonte?.diaInicioCiclo}")

            if (fonte == null || fonte.diaInicioCiclo == null) {

                val (inicio, fim) = DateUtils.periodoMes(ano, mes)
                buscarEAtualizar(inicio, fim, fonteId)
                return@buscarFontePorId
            }

            cicloFonteRepository.buscarPeriodoCiclo(fonte, ano, mes) { periodo ->
                Log.d("DEBUG_LISTA_FONTE", "Inicio: ${periodo.inicio}")
                Log.d("DEBUG_LISTA_FONTE", "Fim: ${periodo.fim}")
                buscarEAtualizar(periodo.inicio, periodo.fim, fonteId)
            }
        }
    }

    private fun buscarEAtualizar(inicio: Long, fim: Long, fonteId: String?) {
        repository.buscarDespesasDoPeriodo(
            inicio,
            fim,
            fonteId
        ) { lista ->
            Log.d("DEBUG_LISTA_FONTE", "Quantidade retornada: ${lista.size}")
            _despesas.value = lista
        }
    }
}
