package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.ContaCorrenteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.data.repository.FechamentoRepository
import com.tgpmoraes.controledespesas.domain.ciclos.AlcanceMudanca
import com.tgpmoraes.controledespesas.domain.ciclos.CiclosCartao
import com.tgpmoraes.controledespesas.domain.ciclos.Fatura
import com.tgpmoraes.controledespesas.domain.ciclos.HistoricoCiclos
import com.tgpmoraes.controledespesas.domain.ciclos.MudancaCiclo
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.LocalDate

/** Situação de um mês em relação ao fechamento mensal. */
enum class SituacaoFechamento { ABERTO, FECHADO_COM_REGISTRO, FECHADO_SEM_REGISTRO }

/** Prévia de uma mudança, antes de salvar. */
data class PreviaMudanca(
    val mes: MesRef,
    val novoDia: Int,
    val alcance: AlcanceMudanca,
    val mudanca: MudancaCiclo,
    val faturaAntes: Fatura,
    val faturaDepois: Fatura,
    val seguinteAntes: Fatura,
    val seguinteDepois: Fatura,
    val situacaoMes: SituacaoFechamento,
    val situacaoSeguinte: SituacaoFechamento
) {
    /** Meses fechados com registro, que precisam ser reprocessados. */
    val mesesParaRecalcular: List<MesRef>
        get() = listOf(mes to situacaoMes, mes.seguinte() to situacaoSeguinte)
            .filter { it.second == SituacaoFechamento.FECHADO_COM_REGISTRO }
            .map { it.first }

    val algumFechadoSemRegistro: Boolean
        get() = situacaoMes == SituacaoFechamento.FECHADO_SEM_REGISTRO ||
            situacaoSeguinte == SituacaoFechamento.FECHADO_SEM_REGISTRO
}

class CartoesViewModel : ViewModel() {

    private val despesaRepository = DespesaRepository()
    private val cicloRepository = CicloFonteRepository()
    private val contaCorrenteRepository = ContaCorrenteRepository()
    private val fechamentoRepository = FechamentoRepository()

    /** Só fontes com diaInicioCiclo (cartões). */
    private val _cartoes = mutableStateOf<List<Fonte>>(emptyList())
    val cartoes: State<List<Fonte>> = _cartoes

    private val _historico = mutableStateOf(HistoricoCiclos())
    val historico: State<HistoricoCiclos> = _historico

    /** Meses com algum registro em "fechamentos". */
    private var mesesComRegistro: Set<MesRef> = emptySet()

    private val _carregado = mutableStateOf(false)
    val carregado: State<Boolean> = _carregado

    private val _mensagem = mutableStateOf<String?>(null)
    val mensagem: State<String?> = _mensagem

    private val _salvando = mutableStateOf(false)
    val salvando: State<Boolean> = _salvando

    /** Meses que ainda precisam ser reprocessados (falha ou não pedido). */
    private val _recalculoPendente = mutableStateOf<List<MesRef>>(emptyList())
    val recalculoPendente: State<List<MesRef>> = _recalculoPendente

    private val _recalculando = mutableStateOf(false)
    val recalculando: State<Boolean> = _recalculando

    val mesAtual: MesRef get() = MesRef.de(LocalDate.now())

    init {
        despesaRepository.buscarFontes { fontes ->
            _cartoes.value = fontes.filter { it.diaInicioCiclo != null }.sortedBy { it.nome.lowercase() }
        }
        recarregar()
    }

    fun recarregar() {
        cicloRepository.carregarHistorico { historico ->
            _historico.value = historico
            contaCorrenteRepository.buscarRegistrosDesde(mesAtual.mais(-8).ano) { registros ->
                mesesComRegistro = registros.map { MesRef(it.ano, it.mes) }.toSet()
                _carregado.value = true
            }
        }
    }

    /** Últimos 6 meses, o atual e os próximos 2. */
    fun mesesExibidos(): List<MesRef> = (-6..2).map { mesAtual.mais(it) }

    fun fatura(fonte: Fonte, mes: MesRef): Fatura = _historico.value.fatura(fonte, mes)!!

    fun diaVigente(fonte: Fonte, mes: MesRef): Int =
        CiclosCartao.diaVigente(_historico.value.daFonte(fonte.id), fonte.diaInicioCiclo!!, mes)

    fun situacao(mes: MesRef): SituacaoFechamento = when {
        mes in mesesComRegistro -> SituacaoFechamento.FECHADO_COM_REGISTRO
        mes < mesAtual -> SituacaoFechamento.FECHADO_SEM_REGISTRO
        else -> SituacaoFechamento.ABERTO
    }

    fun previa(fonte: Fonte, mes: MesRef, novoDia: Int, alcance: AlcanceMudanca): PreviaMudanca {
        val historico = _historico.value.daFonte(fonte.id)
        val diaFonte = fonte.diaInicioCiclo!!
        val mudanca = CiclosCartao.planejarMudanca(historico, diaFonte, mes, novoDia, alcance)
        val (depois, fonteDepois) = CiclosCartao.aplicar(historico, diaFonte, mudanca)
        return PreviaMudanca(
            mes = mes,
            novoDia = novoDia,
            alcance = alcance,
            mudanca = mudanca,
            faturaAntes = CiclosCartao.fatura(historico, diaFonte, mes),
            faturaDepois = CiclosCartao.fatura(depois, fonteDepois, mes),
            seguinteAntes = CiclosCartao.fatura(historico, diaFonte, mes.seguinte()),
            seguinteDepois = CiclosCartao.fatura(depois, fonteDepois, mes.seguinte()),
            situacaoMes = situacao(mes),
            situacaoSeguinte = situacao(mes.seguinte())
        )
    }

    fun salvar(fonte: Fonte, previa: PreviaMudanca, onSalvo: () -> Unit) {
        if (_salvando.value) return
        _salvando.value = true
        cicloRepository.aplicarMudanca(fonte.id, previa.mudanca) { erro ->
            _salvando.value = false
            if (erro != null) {
                _mensagem.value = "Não foi possível salvar: ${erro.message}"
                return@aplicarMudanca
            }
            _recalculoPendente.value = (_recalculoPendente.value + previa.mesesParaRecalcular).distinct().sorted()
            _mensagem.value = buildString {
                append("Ciclo salvo.")
                if (previa.algumFechadoSemRegistro) {
                    append(" O período muda nas listas, mas o saldo de mês fechado pela versão antiga não será recalculado.")
                }
            }
            recarregar()
            onSalvo()
        }
    }

    /** Reprocessa M e depois M+1 (só os que têm registro). */
    fun recalcularSaldos() {
        val meses = _recalculoPendente.value
        if (meses.isEmpty() || _recalculando.value) return
        _recalculando.value = true
        fechamentoRepository.reprocessarEmSequencia(meses) { feitos, erro ->
            _recalculando.value = false
            _recalculoPendente.value = meses - feitos.toSet()
            _mensagem.value = if (erro == null)
                "Saldos recalculados: ${feitos.joinToString { it.rotulo() }}."
            else
                "Falha ao recalcular $erro. Os saldos continuam desatualizados; tente de novo."
        }
    }
}
