package com.tgpmoraes.controledespesas.ui.viewmodel

import android.util.Log
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.domain.util.DateUtils

class ListaDespesasViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _despesas = mutableStateOf<List<Despesa>>(emptyList())
    val despesas: State<List<Despesa>> = _despesas

    private var inicioAtual: Long = 0L
    private var fimAtual: Long = 0L

    // Null até a primeira resposta do Firestore: sem as fontes, os ciclos
    // de cartão ficariam vazios e as despesas de cartão seriam descartadas.
    private var fontes: List<Fonte>? = null

    private data class Consulta(val ano: Int, val mes: Int, val classificacaoFiltro: String?)

    /** Mês e filtro exibidos; recarregados quando as fontes mudam. */
    private var consultaAtual: Consulta? = null

    /** Descarta respostas de consultas que já foram substituídas. */
    private var cargaAtual = 0

    init {
        repository.buscarFontes {
            fontes = it
            recarregar()
        }
    }

    fun carregarDespesasDoMes(
        ano: Int,
        mes: Int,
        classificacaoFiltro: String? = null
    ) {
        Log.d("FILTRO", "Filtro recebido: $classificacaoFiltro")
        val nova = Consulta(ano, mes, classificacaoFiltro)
        if (nova != consultaAtual) {
            _despesas.value = emptyList()
            consultaAtual = nova
        }
        recarregar()
    }

    /** Busca a consulta atual, se as fontes já chegaram. */
    private fun recarregar() {
        val carga = ++cargaAtual
        val (ano, mes, classificacaoFiltro) = consultaAtual ?: return
        val fontes = fontes ?: return

        // 📅 período do mês (débito)
        val (inicioMes, fimMes) = DateUtils.periodoMes(ano, mes)

        // 🔁 ciclos por fonte (crédito) — busca o período de cada uma via
        // histórico (CicloFonteRepository), que pode envolver leitura/escrita
        // assíncrona no Firestore, por isso o resultado é agregado em callback
        val fontesCartao = fontes.filter { it.diaInicioCiclo != null }

        if (fontesCartao.isEmpty()) {
            carregarComPeriodos(carga, fontes, inicioMes, fimMes, emptyMap(), classificacaoFiltro)
            return
        }

        val ciclosPorFonte = mutableMapOf<String, Pair<Long, Long>>()
        var processadas = 0

        for (fonte in fontesCartao) {
            cicloFonteRepository.buscarPeriodoCiclo(fonte, ano, mes) { periodo ->
                if (carga != cargaAtual) return@buscarPeriodoCiclo

                ciclosPorFonte[fonte.id] = periodo.inicio to periodo.fim
                processadas++

                if (processadas == fontesCartao.size) {
                    carregarComPeriodos(
                        carga, fontes, inicioMes, fimMes, ciclosPorFonte, classificacaoFiltro
                    )
                }
            }
        }
    }

    private fun carregarComPeriodos(
        carga: Int,
        fontes: List<Fonte>,
        inicioMes: Long,
        fimMes: Long,
        ciclosPorFonte: Map<String, Pair<Long, Long>>,
        classificacaoFiltro: String?
    ) {

        // 🔍 intervalo mínimo para uma única query
        inicioAtual = listOf(
            inicioMes,
            ciclosPorFonte.values.minOfOrNull { it.first }
        ).filterNotNull().minOrNull()!!

        fimAtual = listOf(
            fimMes,
            ciclosPorFonte.values.maxOfOrNull { it.second }
        ).filterNotNull().maxOrNull()!!

        repository.buscarDespesasDoPeriodo(
            inicio = inicioAtual,
            fim = fimAtual,
            null,
            classificacaoNome = classificacaoFiltro
        ) { despesas ->
            if (carga != cargaAtual) return@buscarDespesasDoPeriodo

            val despesasValidas = despesas.filter { despesa ->

                val fonte = fontes.find { it.id == despesa.fonteId }

                when (fonte?.diaInicioCiclo) {
                    null -> despesa.data >= inicioMes && despesa.data < fimMes
                    else -> {
                        val (inicio, fim) =
                            ciclosPorFonte[fonte.id] ?: return@filter false

                        despesa.data >= inicio && despesa.data < fim
                    }
                }
            }

            _despesas.value = despesasValidas
        }
    }

    fun excluirDespesa(despesa: Despesa) {

        // 🔁 exclui recorrência se existir
        despesa.recorrenteId
            ?.takeIf { it.isNotBlank() }
            ?.let { repository.excluirDespesaRecorrente(it) }

        repository.excluirDespesa(despesa.id)

        // 🔄 recarrega lista com mesmo período
        repository.buscarDespesasDoPeriodo(inicioAtual, fimAtual, null) { despesas ->
            _despesas.value = despesas
        }
    }
}
