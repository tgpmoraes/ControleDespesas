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
import com.tgpmoraes.controledespesas.data.repository.ReceitaRepository
import com.tgpmoraes.controledespesas.domain.ciclos.PeriodosDoMes
import com.tgpmoraes.controledespesas.domain.metas.Disponivel
import com.tgpmoraes.controledespesas.domain.metas.PainelMetas
import com.tgpmoraes.controledespesas.domain.metas.TipoMes
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.LocalDate

class DashboardMetasViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val contaCorrenteRepository = ContaCorrenteRepository()
    private val cicloFonteRepository = CicloFonteRepository()
    private val receitaRepository = ReceitaRepository()

    private val _metas = mutableStateOf<List<MetaResumo>>(emptyList())
    val metas: State<List<MetaResumo>> = _metas

    // Null até a primeira resposta do Firestore: sem as fontes, os ciclos
    // de cartão ficariam vazios e as despesas de cartão seriam descartadas.
    private var classificacoes: List<Classificacao>? = null
    private var fontes: List<Fonte>? = null

    /**
     * Identifica a carga mais recente. Cada resposta assíncrona confere se
     * ainda é a carga atual antes de publicar, para que trocar de mês
     * rapidamente não deixe na tela o resultado de um mês anterior.
     */
    private var cargaAtual = 0
    private var mesExibido: Pair<Int, Int>? = null

    init {
        // Listeners: a cada mudança, recalcula o mês selecionado.
        repository.buscarClassificacoes {
            classificacoes = it
            recarregar()
        }
        repository.buscarFontes {
            fontes = it
            recarregar()
        }
    }

    fun carregarMetasDoMes(ano: Int, mes: Int) {
        if (mesExibido != ano to mes) {
            _metas.value = emptyList()
            mesExibido = ano to mes
        }
        recarregar()
    }

    /** Calcula o mês selecionado, se fontes e classificações já chegaram. */
    private fun recarregar() {
        val carga = ++cargaAtual

        val (ano, mes) = mesExibido ?: return
        val fontes = fontes ?: return
        val classificacoes = classificacoes ?: return

        // Lê o histórico de ciclos a cada carga (sem gravar), para refletir
        // mudanças feitas na tela Cartões.
        cicloFonteRepository.carregarHistorico { historico ->
            if (carga != cargaAtual) return@carregarHistorico
            val periodos = PeriodosDoMes.calcular(fontes, historico, MesRef(ano, mes))

            repository.buscarDespesasDoPeriodo(periodos.inicioBusca, periodos.fimBusca, null) { despesas ->
                if (carga != cargaAtual) return@buscarDespesasDoPeriodo

                val despesasValidas = despesas.filter { periodos.contem(it) }

                buscarDisponiveis(ano, mes) { disponivel ->
                    if (carga != cargaAtual) return@buscarDisponiveis
                    _metas.value = PainelMetas.montarMetas(
                        classificacoes, despesasValidas, MesRef(ano, mes), disponivel
                    )
                }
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
        val mesRef = MesRef(ano, mes)

        when (tipo) {
            TipoMes.ATUAL -> contaCorrenteRepository.buscarSaldos { saldos ->
                val (inicio, fim) = DateUtils.periodoMes(ano, mes)
                receitaRepository.buscarDoPeriodo(inicio, fim) { receitas ->
                    // Crédito das receitas do mês em aberto: ainda não está no saldo.
                    val creditos = receitas
                        .filter { it.classificacaoTributosId != null }
                        .groupBy { it.classificacaoTributosId }
                        .mapValues { (_, lista) -> lista.sumOf { it.valorTributos } }
                    callback {
                        PainelMetas.escolherDisponivel(
                            tipo, it, saldos[it.id], null, mesRef, creditos[it.id] ?: 0.0
                        )
                    }
                }
            }
            TipoMes.PASSADO -> contaCorrenteRepository.buscarRegistrosDoMes(ano, mes) { registros ->
                callback {
                    val registro = registros[it.id]
                    PainelMetas.escolherDisponivel(
                        tipo, it, null, registro?.saldoInicial, mesRef,
                        registro?.creditoReceitas ?: 0.0
                    )
                }
            }
            TipoMes.FUTURO -> callback {
                PainelMetas.escolherDisponivel(tipo, it, null, null, mesRef)
            }
        }
    }
}
