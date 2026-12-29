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
import com.tgpmoraes.controledespesas.domain.metas.Disponivel
import com.tgpmoraes.controledespesas.domain.metas.PainelMetas
import com.tgpmoraes.controledespesas.domain.metas.TipoMes
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import java.time.LocalDate

class DashboardMetasViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val contaCorrenteRepository = ContaCorrenteRepository()
    private val cicloFonteRepository = CicloFonteRepository()

    private val _metas = mutableStateOf<List<MetaResumo>>(emptyList())
    val metas: State<List<MetaResumo>> = _metas

    private var classificacoes: List<Classificacao> = emptyList()
    private var fontes: List<Fonte> = emptyList()

    /**
     * Identifica a carga mais recente. Cada resposta assíncrona confere se
     * ainda é a carga atual antes de publicar, para que trocar de mês
     * rapidamente não deixe na tela o resultado de um mês anterior.
     */
    private var cargaAtual = 0
    private var mesExibido: Pair<Int, Int>? = null

    init {
        repository.buscarClassificacoes { classificacoes = it }
        repository.buscarFontes { fontes = it }
    }

    fun carregarMetasDoMes(ano: Int, mes: Int) {
        val carga = ++cargaAtual

        if (mesExibido != ano to mes) {
            _metas.value = emptyList()
            mesExibido = ano to mes
        }

        val (inicioMes, fimMes) = DateUtils.periodoMes(ano, mes)

        val fontesCartao = fontes.filter { it.diaInicioCiclo != null }

        if (fontesCartao.isEmpty()) {
            carregarComPeriodos(carga, ano, mes, inicioMes, fimMes, emptyMap())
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
                    carregarComPeriodos(carga, ano, mes, inicioMes, fimMes, ciclosPorFonte)
                }
            }
        }
    }

    private fun carregarComPeriodos(
        carga: Int,
        ano: Int,
        mes: Int,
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
            if (carga != cargaAtual) return@buscarDespesasDoPeriodo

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

            buscarDisponiveis(ano, mes) { disponivel ->
                if (carga != cargaAtual) return@buscarDisponiveis
                _metas.value = PainelMetas.montarMetas(classificacoes, despesasValidas, disponivel)
            }
        }
    }

    /**
     * Lê, a cada carga, a fonte do disponível conforme o mês: saldo atual
     * (conta_corrente), histórico (fechamentos) ou nenhuma (mês futuro).
     */
    private fun buscarDisponiveis(
        ano: Int,
        mes: Int,
        callback: ((Classificacao) -> Disponivel) -> Unit
    ) {
        val hoje = LocalDate.now()
        val tipo = PainelMetas.tipoMes(ano, mes, hoje.year, hoje.monthValue)

        when (tipo) {
            TipoMes.ATUAL -> contaCorrenteRepository.buscarSaldos { saldos ->
                callback { PainelMetas.escolherDisponivel(tipo, it, saldos[it.id], null) }
            }
            TipoMes.PASSADO -> contaCorrenteRepository.buscarSaldosIniciais(ano, mes) { iniciais ->
                callback { PainelMetas.escolherDisponivel(tipo, it, null, iniciais[it.id]) }
            }
            TipoMes.FUTURO -> callback {
                PainelMetas.escolherDisponivel(tipo, it, null, null)
            }
        }
    }
}
