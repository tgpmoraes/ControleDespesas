package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.data.repository.FonteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar
import android.util.Log

class ListaDespesasFonteViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val fonteRepository = FonteRepository()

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

            val (inicio, fim) = calcularPeriodo(
                ano,
                mes,
                fonte?.diaInicioCiclo
            )

            Log.d("DEBUG_LISTA_FONTE", "Inicio: $inicio")
            Log.d("DEBUG_LISTA_FONTE", "Fim: $fim")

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

    private fun calcularPeriodo(
        ano: Int,
        mes: Int,
        diaInicioCiclo: Int?
    ): Pair<Long, Long> {

        val inicio = Calendar.getInstance()
        val fim = Calendar.getInstance()

        if (diaInicioCiclo == null) {

            inicio.set(ano, mes - 1, 1, 0, 0, 0)
            inicio.set(Calendar.MILLISECOND, 0)

            fim.time = inicio.time
            fim.add(Calendar.MONTH, 1)

        } else {

            fim.set(ano, mes - 1, diaInicioCiclo, 0, 0, 0)
            fim.set(Calendar.MILLISECOND, 0)

            inicio.time = fim.time
            inicio.add(Calendar.MONTH, -1)
        }

        return Pair(inicio.timeInMillis, fim.timeInMillis)
    }
}
