package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.ListenerRegistration
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.Receita
import com.tgpmoraes.controledespesas.data.repository.ClassificacaoRepository
import com.tgpmoraes.controledespesas.data.repository.ContaCorrenteRepository
import com.tgpmoraes.controledespesas.data.repository.FechamentoRepository
import com.tgpmoraes.controledespesas.data.repository.PlanejamentoRepository
import com.tgpmoraes.controledespesas.data.repository.ReceitaRepository
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.LocalDate

data class TotaisReceitas(val bruto: Double, val tributos: Double, val liquido: Double)

class ReceitasViewModel : ViewModel() {

    private val receitaRepository = ReceitaRepository()
    private val contaCorrenteRepository = ContaCorrenteRepository()
    private val fechamentoRepository = FechamentoRepository()

    private val _receitas = mutableStateOf<List<Receita>>(emptyList())
    val receitas: State<List<Receita>> = _receitas

    private val _planejamento = mutableStateOf<Planejamento?>(null)
    val planejamento: State<Planejamento?> = _planejamento

    private val _classificacoes = mutableStateOf<List<Classificacao>>(emptyList())
    val classificacoes: State<List<Classificacao>> = _classificacoes

    /** True quando o mês exibido já tem registro em "fechamentos". */
    private val _mesFechado = mutableStateOf(false)
    val mesFechado: State<Boolean> = _mesFechado

    /** Mensagem de resultado ou erro (gravação, recálculo). */
    private val _mensagem = mutableStateOf<String?>(null)
    val mensagem: State<String?> = _mensagem

    /** Há alteração em mês fechado ainda sem recálculo dos saldos. */
    private val _recalculoPendente = mutableStateOf(false)
    val recalculoPendente: State<Boolean> = _recalculoPendente

    private val _recalculando = mutableStateOf(false)
    val recalculando: State<Boolean> = _recalculando

    private var mes: MesRef? = null
    private var carga = 0
    private val ouvintes = mutableListOf<ListenerRegistration>()

    init {
        ouvintes += PlanejamentoRepository().escutar { _planejamento.value = it }
        ouvintes += ClassificacaoRepository().escutar { _classificacoes.value = it }
    }

    override fun onCleared() {
        ouvintes.forEach { it.remove() }
    }

    fun carregar(mes: MesRef) {
        if (this.mes != mes) {
            _receitas.value = emptyList()
            _recalculoPendente.value = false
            _mensagem.value = null
        }
        this.mes = mes
        recarregar()
    }

    private fun recarregar() {
        val mes = mes ?: return
        val atual = ++carga
        val (inicio, fim) = DateUtils.periodoMes(mes.ano, mes.mes)
        receitaRepository.buscarDoPeriodo(inicio, fim) {
            if (atual == carga) _receitas.value = it
        }
        contaCorrenteRepository.buscarRegistrosDoMes(mes.ano, mes.mes) {
            if (atual == carga) _mesFechado.value = it.isNotEmpty()
        }
    }

    fun totais(): TotaisReceitas {
        val lista = _receitas.value
        val bruto = lista.sumOf { it.valorBruto }
        val tributos = lista.sumOf { it.valorTributos }
        return TotaisReceitas(bruto, tributos, bruto - tributos)
    }

    fun salvar(receita: Receita, onSalva: () -> Unit) {
        val mesesAfetados = setOfNotNull(
            mesDe(receita.data),
            _receitas.value.find { it.id == receita.id }?.let { mesDe(it.data) }
        )
        receitaRepository.salvar(receita) { erro ->
            if (erro != null) {
                _mensagem.value = "Não foi possível salvar: ${erro.message}"
                return@salvar
            }
            _mensagem.value = "Receita salva."
            marcarRecalculo(mesesAfetados)
            recarregar()
            onSalva()
        }
    }

    fun excluir(receita: Receita) {
        receitaRepository.excluir(receita.id) { erro ->
            if (erro != null) {
                _mensagem.value = "Não foi possível excluir: ${erro.message}"
                return@excluir
            }
            _mensagem.value = "Receita excluída."
            marcarRecalculo(setOf(mesDe(receita.data)))
            recarregar()
        }
    }

    private fun mesDe(millis: Long) = MesRef.deMillis(millis)

    /** Meses fechados (com registro) cujo crédito ficou desatualizado. */
    private var mesesParaRecalcular: List<MesRef> = emptyList()

    private fun marcarRecalculo(meses: Set<MesRef>) {
        val atual = MesRef.de(LocalDate.now())
        val passados = meses.filter { it < atual }.sorted()
        if (passados.isEmpty()) return
        // Confere quais têm registro: só esses podem ser reprocessados.
        val comRegistro = mutableListOf<MesRef>()
        var restantes = passados.size
        for (m in passados) {
            contaCorrenteRepository.buscarRegistrosDoMes(m.ano, m.mes) { registros ->
                if (registros.isNotEmpty()) comRegistro += m
                if (--restantes == 0 && comRegistro.isNotEmpty()) {
                    mesesParaRecalcular = (mesesParaRecalcular + comRegistro).distinct().sorted()
                    _recalculoPendente.value = true
                }
            }
        }
    }

    /** Reprocessa os meses fechados alterados, do mais antigo ao mais novo. */
    fun recalcularSaldos() {
        if (_recalculando.value) return
        _recalculando.value = true
        fechamentoRepository.reprocessarEmSequencia(mesesParaRecalcular) { feitos, erro ->
            _recalculando.value = false
            mesesParaRecalcular = mesesParaRecalcular - feitos.toSet()
            if (erro == null) {
                _recalculoPendente.value = false
                _mensagem.value = "Saldos recalculados: ${feitos.joinToString { it.rotulo() }}."
            } else {
                _mensagem.value = "Falha ao recalcular $erro. Tente de novo."
            }
        }
    }
}
