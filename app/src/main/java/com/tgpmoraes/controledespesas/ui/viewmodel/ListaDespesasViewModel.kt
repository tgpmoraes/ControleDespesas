package com.tgpmoraes.controledespesas.ui.viewmodel

import android.util.Log
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.domain.ciclos.PeriodosDoMes
import com.tgpmoraes.controledespesas.domain.metas.FiltroClassificacao
import com.tgpmoraes.controledespesas.domain.util.MesRef

class ListaDespesasViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _despesas = mutableStateOf<List<Despesa>>(emptyList())
    val despesas: State<List<Despesa>> = _despesas

    // Null até a primeira resposta do Firestore: sem as fontes, os ciclos
    // de cartão ficariam vazios e as despesas de cartão seriam descartadas.
    private var fontes: List<Fonte>? = null

    // Null até a primeira resposta: sem elas não dá para saber quais
    // classificações não existem mais (filtro "Sem classificação").
    private var idsClassificacoes: Set<String>? = null

    private data class Consulta(val ano: Int, val mes: Int, val filtro: FiltroClassificacao)

    /** Mês e filtro exibidos; recarregados quando as fontes mudam. */
    private var consultaAtual: Consulta? = null

    /** Descarta respostas de consultas que já foram substituídas. */
    private var cargaAtual = 0

    init {
        repository.buscarFontes {
            fontes = it
            recarregar()
        }
        repository.buscarClassificacoes { lista ->
            idsClassificacoes = lista.map { it.id }.toSet()
            recarregar()
        }
    }

    fun carregarDespesasDoMes(
        ano: Int,
        mes: Int,
        filtro: FiltroClassificacao = FiltroClassificacao.Todas
    ) {
        Log.d("FILTRO", "Filtro recebido: $filtro")
        val nova = Consulta(ano, mes, filtro)
        if (nova != consultaAtual) {
            _despesas.value = emptyList()
            consultaAtual = nova
        }
        recarregar()
    }

    /** Busca a consulta atual, se as fontes já chegaram. */
    private fun recarregar() {
        val carga = ++cargaAtual
        val (ano, mes, filtro) = consultaAtual ?: return
        val fontes = fontes ?: return
        val ids = idsClassificacoes ?: return

        // Débito usa o mês civil e cartão, a fatura do mês, calculada em
        // memória a partir do histórico (sem gravar em ciclosFonte).
        cicloFonteRepository.carregarHistorico { historico ->
            if (carga != cargaAtual) return@carregarHistorico
            val periodos = PeriodosDoMes.calcular(fontes, historico, MesRef(ano, mes))

            // O filtro de classificação é feito aqui, pelo id (como no
            // painel), e não na consulta.
            repository.buscarDespesasDoPeriodo(
                inicio = periodos.inicioBusca,
                fim = periodos.fimBusca,
                null
            ) { despesas ->
                if (carga != cargaAtual) return@buscarDespesasDoPeriodo
                _despesas.value = despesas.filter { periodos.contem(it) && filtro.aceita(it, ids) }
            }
        }
    }

    fun excluirDespesa(despesa: Despesa) {

        // 🔁 exclui recorrência se existir
        despesa.recorrenteId
            ?.takeIf { it.isNotBlank() }
            ?.let { repository.excluirDespesaRecorrente(it) }

        // 🔄 depois da exclusão, recarrega com o mesmo mês, ciclos e filtro
        repository.excluirDespesa(despesa.id) {
            recarregar()
        }
    }
}
