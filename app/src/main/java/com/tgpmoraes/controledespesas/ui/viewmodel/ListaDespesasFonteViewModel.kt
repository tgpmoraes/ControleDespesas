package com.tgpmoraes.controledespesas.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.data.repository.FonteRepository
import com.tgpmoraes.controledespesas.domain.ciclos.PeriodosDoMes
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class ListaDespesasFonteViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val fonteRepository = FonteRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _despesas = MutableStateFlow<List<Despesa>>(emptyList())
    val despesas: StateFlow<List<Despesa>> = _despesas

    /** Nome atual de cada classificação, por id (a despesa guarda só uma cópia do nome). */
    private val _nomesClassificacao = MutableStateFlow<Map<String, String>>(emptyMap())
    val nomesClassificacao: StateFlow<Map<String, String>> = _nomesClassificacao

    private val _nomeFonte = MutableStateFlow<String?>(null)
    val nomeFonte: StateFlow<String?> = _nomeFonte

    init {
        repository.buscarClassificacoes { lista ->
            _nomesClassificacao.value = lista.associate { it.id to it.nome }
        }
    }

    fun carregarDespesas(
        ano: Int,
        mes: Int,
        fonteId: String?
    ) {

        Log.d("DEBUG_LISTA_FONTE", "Carregando despesas...")
        Log.d("DEBUG_LISTA_FONTE", "FonteId recebida: $fonteId")

        fonteRepository.buscarFontePorId(fonteId) { fonte ->

            Log.d("DEBUG_LISTA_FONTE", "Fonte encontrada: ${fonte?.nome}")
            _nomeFonte.value = fonte?.nome
            Log.d("DEBUG_LISTA_FONTE", "DiaInicioCiclo: ${fonte?.diaInicioCiclo}")

            if (fonte == null || fonte.diaInicioCiclo == null) {

                val (inicio, fim) = DateUtils.periodoMes(ano, mes)
                buscarEAtualizar(inicio, fim, fonteId)
                return@buscarFontePorId
            }

            // Fatura calculada em memória, sem gravar em ciclosFonte.
            cicloFonteRepository.carregarHistorico { historico ->
                val periodos = PeriodosDoMes.calcular(listOf(fonte), historico, MesRef(ano, mes))
                val (inicio, fim) = periodos.porFonte.getValue(fonte.id)
                Log.d("DEBUG_LISTA_FONTE", "Inicio: $inicio")
                Log.d("DEBUG_LISTA_FONTE", "Fim: $fim")
                buscarEAtualizar(inicio, fim, fonteId)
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
            _despesas.value = lista.sortedByDescending { it.data }
        }
    }
}
