package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.ContaCorrenteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.domain.metas.PainelMetas
import com.tgpmoraes.controledespesas.domain.util.DateUtils

class DashboardMetasViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val contaCorrenteRepository = ContaCorrenteRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _metas = mutableStateOf<List<MetaResumo>>(emptyList())
    val metas: State<List<MetaResumo>> = _metas

    private var classificacoes: List<Classificacao> = emptyList()
    private var fontes: List<Fonte> = emptyList()
    private var saldosPorClassificacao: Map<String, Double> = emptyMap()

    init {
        repository.buscarClassificacoes { classificacoes = it }
        repository.buscarFontes { fontes = it }
        contaCorrenteRepository.buscarSaldos { saldosPorClassificacao = it }
    }

    fun carregarMetasDoMes(ano: Int, mes: Int) {

        val (inicioMes, fimMes) = DateUtils.periodoMes(ano, mes)

        val fontesCartao = fontes.filter { it.diaInicioCiclo != null }

        if (fontesCartao.isEmpty()) {
            carregarComPeriodos(inicioMes, fimMes, emptyMap())
            return
        }

        val ciclosPorFonte = mutableMapOf<String, Pair<Long, Long>>()
        var processadas = 0

        for (fonte in fontesCartao) {
            cicloFonteRepository.buscarPeriodoCiclo(fonte, ano, mes) { periodo ->

                ciclosPorFonte[fonte.id] = periodo.inicio to periodo.fim
                processadas++

                if (processadas == fontesCartao.size) {
                    carregarComPeriodos(inicioMes, fimMes, ciclosPorFonte)
                }
            }
        }
    }

    private fun carregarComPeriodos(
        inicioMes: Long,
        fimMes: Long,
        ciclosPorFonte: Map<String, Pair<Long, Long>>
    ) {

        val inicioBusca = listOf(
            inicioMes,
            ciclosPorFonte.values.minOfOrNull { it.first }
        ).filterNotNull().minOrNull()!!

        val fimBusca = listOf(
            fimMes,
            ciclosPorFonte.values.maxOfOrNull { it.second }
        ).filterNotNull().maxOrNull()!!

        repository.buscarDespesasDoPeriodo(inicioBusca, fimBusca, null) { despesas ->

            val despesasValidas = despesas.filter { despesa ->
                val fonte = fontes.find { it.id == despesa.fonteId }
                when (fonte?.diaInicioCiclo) {
                    null -> despesa.data >= inicioMes && despesa.data < fimMes
                    else -> {
                        val (inicio, fim) = ciclosPorFonte[fonte.id] ?: return@filter false
                        despesa.data >= inicio && despesa.data < fim
                    }
                }
            }

            // Usa saldo da conta corrente; fallback para metaMensal
            _metas.value = PainelMetas.montarMetas(classificacoes, despesasValidas) {
                saldosPorClassificacao[it.id] ?: it.metaMensal
            }
        }
    }
}
