package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.model.DespesaRecorrente
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.Receita
import com.tgpmoraes.controledespesas.data.model.RegistroFechamento
import com.tgpmoraes.controledespesas.data.model.Ressarcimento
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao
import com.tgpmoraes.controledespesas.data.repository.CicloFonteRepository
import com.tgpmoraes.controledespesas.data.repository.ContaCorrenteRepository
import com.tgpmoraes.controledespesas.data.repository.DespesaRepository
import com.tgpmoraes.controledespesas.data.repository.PlanejamentoRepository
import com.tgpmoraes.controledespesas.data.repository.ReceitaRepository
import com.tgpmoraes.controledespesas.data.repository.RessarcimentoRepository
import com.tgpmoraes.controledespesas.domain.ciclos.HistoricoCiclos
import com.tgpmoraes.controledespesas.domain.ciclos.PeriodosDoMes
import com.tgpmoraes.controledespesas.domain.metas.PainelMetas
import com.tgpmoraes.controledespesas.domain.metas.TipoMes
import com.tgpmoraes.controledespesas.domain.planejamento.PainelPlanejamento
import com.tgpmoraes.controledespesas.domain.planejamento.Projecao
import com.tgpmoraes.controledespesas.domain.planejamento.ResultadoLivre
import com.tgpmoraes.controledespesas.domain.planejamento.RitmoAno
import com.tgpmoraes.controledespesas.domain.planejamento.RitmoClassificacao
import com.tgpmoraes.controledespesas.domain.planejamento.SituacaoClassificacao
import com.tgpmoraes.controledespesas.domain.planejamento.metaVigente
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import java.time.LocalDate

/** Bloco do topo do painel no mês atual. */
data class PainelMes(
    val baseLiquida: Double,
    val livre: ResultadoLivre,
    val ritmo: RitmoAno?,
    val projecao: Projecao,
    val recebidoLiquido: Double,
    /** Null quando o início do controle não foi informado. */
    val reserva: Double?,
    val inicioControle: MesRef?
)

/** Informações extras de um cartão do painel. */
data class DetalheMeta(
    val ritmo: RitmoClassificacao? = null,
    val proximoPagamento: Despesa? = null,
    val reverMeta: Boolean = false,
    /** Ressarcíveis no mês atual: os ressarcimentos lançados no mês. */
    val ressarcimentos: List<Ressarcimento> = emptyList(),
    /** True quando dá para lançar ressarcimento (ressarcível, mês atual). */
    val podeRessarcir: Boolean = false
)

class DashboardMetasViewModel : ViewModel() {

    private val repository = DespesaRepository()
    private val contaCorrenteRepository = ContaCorrenteRepository()
    private val cicloFonteRepository = CicloFonteRepository()
    private val receitaRepository = ReceitaRepository()
    private val ressarcimentoRepository = RessarcimentoRepository()

    /** Mensagem de erro ao lançar ou excluir um ressarcimento, ou null. */
    private val _erroRessarcimento = mutableStateOf<String?>(null)
    val erroRessarcimento: State<String?> = _erroRessarcimento

    private val _metas = mutableStateOf<List<MetaResumo>>(emptyList())
    val metas: State<List<MetaResumo>> = _metas

    /** Null fora do mês atual, sem planejamento ou durante a carga. */
    private val _painel = mutableStateOf<PainelMes?>(null)
    val painel: State<PainelMes?> = _painel

    /** True no mês atual quando configuracoes/planejamento não existe. */
    private val _semPlanejamento = mutableStateOf(false)
    val semPlanejamento: State<Boolean> = _semPlanejamento

    private val _detalhes = mutableStateOf<Map<String, DetalheMeta>>(emptyMap())
    val detalhes: State<Map<String, DetalheMeta>> = _detalhes

    // Null até a primeira resposta do Firestore: sem as fontes, os ciclos
    // de cartão ficariam vazios e as despesas de cartão seriam descartadas.
    private var classificacoes: List<Classificacao>? = null
    private var fontes: List<Fonte>? = null
    private var planejamento: Planejamento? = null
    private var planejamentoLido = false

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
        PlanejamentoRepository().escutar {
            planejamento = it
            planejamentoLido = true
            recarregar()
        }
    }

    fun carregarMetasDoMes(ano: Int, mes: Int) {
        if (mesExibido != ano to mes) {
            _metas.value = emptyList()
            _painel.value = null
            _detalhes.value = emptyMap()
            mesExibido = ano to mes
        }
        recarregar()
    }

    /**
     * Lança um ressarcimento com a data de hoje. Ele entra no disponível
     * do mês atual e no fechamento deste mês.
     */
    fun registrarRessarcimento(classificacaoId: String, valor: Double, descricao: String) {
        val agora = System.currentTimeMillis()
        val r = Ressarcimento(
            classificacaoId = classificacaoId,
            descricao = descricao.trim(),
            valor = Math.round(valor * 100) / 100.0,
            data = DateUtils.inicioDoDia(LocalDate.now()),
            criadoEm = agora
        )
        ressarcimentoRepository.criar(r) { erro -> aposGravarRessarcimento(erro, "lançar") }
    }

    fun excluirRessarcimento(id: String) {
        ressarcimentoRepository.excluir(id) { erro -> aposGravarRessarcimento(erro, "excluir") }
    }

    fun limparErroRessarcimento() {
        _erroRessarcimento.value = null
    }

    private fun aposGravarRessarcimento(erro: Exception?, acao: String) {
        _erroRessarcimento.value = erro?.let { "Não foi possível $acao o ressarcimento: ${it.message}" }
        recarregar()
    }

    /** Calcula o mês selecionado, se fontes e classificações já chegaram. */
    private fun recarregar() {
        val carga = ++cargaAtual

        val (ano, mes) = mesExibido ?: return
        val fontes = fontes ?: return
        val classificacoes = classificacoes ?: return
        val mesRef = MesRef(ano, mes)
        val hoje = LocalDate.now()
        val tipo = PainelMetas.tipoMes(ano, mes, hoje.year, hoje.monthValue)

        // Lê o histórico de ciclos a cada carga (sem gravar), para refletir
        // mudanças feitas na tela Cartões.
        cicloFonteRepository.carregarHistorico { historico ->
            if (carga != cargaAtual) return@carregarHistorico
            val periodos = PeriodosDoMes.calcular(fontes, historico, mesRef)

            repository.buscarDespesasDoPeriodo(periodos.inicioBusca, periodos.fimBusca, null) { despesas ->
                if (carga != cargaAtual) return@buscarDespesasDoPeriodo
                val doMes = despesas.filter { periodos.contem(it) }

                when (tipo) {
                    TipoMes.ATUAL -> carregarMesAtual(carga, mesRef, hoje, classificacoes, fontes, historico, doMes)
                    TipoMes.PASSADO -> contaCorrenteRepository.buscarRegistrosDoMes(ano, mes) { registros ->
                        if (carga != cargaAtual) return@buscarRegistrosDoMes
                        _metas.value = PainelMetas.montarMetas(classificacoes, doMes, mesRef) {
                            val r = registros[it.id]
                            PainelMetas.escolherDisponivel(
                                tipo, it, null, r?.saldoInicial, mesRef, r?.creditoReceitas ?: 0.0
                            )
                        }
                        publicarDetalhesSimples(classificacoes, hoje)
                    }
                    TipoMes.FUTURO -> {
                        _metas.value = PainelMetas.montarMetas(classificacoes, doMes, mesRef) {
                            PainelMetas.escolherDisponivel(tipo, it, null, null, mesRef)
                        }
                        publicarDetalhesSimples(classificacoes, hoje)
                    }
                }
            }
        }
    }

    private fun publicarDetalhesSimples(classificacoes: List<Classificacao>, hoje: LocalDate) {
        _painel.value = null
        _semPlanejamento.value = false
        _detalhes.value = classificacoes.associate {
            it.id to DetalheMeta(reverMeta = PainelPlanejamento.precisaRever(it, MesRef.de(hoje)))
        }
    }

    /**
     * Mês atual: lê em paralelo saldos, receitas, fechamentos, despesas
     * futuras e recorrentes, e monta as metas e o bloco do topo.
     */
    private fun carregarMesAtual(
        carga: Int,
        mes: MesRef,
        hoje: LocalDate,
        classificacoes: List<Classificacao>,
        fontes: List<Fonte>,
        historico: HistoricoCiclos,
        doMes: List<Despesa>
    ) {
        val plano = planejamento
        val inicioControle = MesRef.ler(plano?.inicioControle)

        var saldos: Map<String, Double> = emptyMap()
        var receitas: List<Receita> = emptyList()
        var registros: List<RegistroFechamento> = emptyList()
        var futuras: List<Despesa> = emptyList()
        var recorrentes: List<DespesaRecorrente> = emptyList()
        var ressarcimentos: List<Ressarcimento> = emptyList()

        var pendentes = 6
        fun concluir() {
            if (--pendentes > 0 || carga != cargaAtual) return
            montarMesAtual(
                mes, hoje, classificacoes, fontes, historico, doMes,
                plano, inicioControle, saldos, receitas, registros, futuras, recorrentes, ressarcimentos
            )
        }

        contaCorrenteRepository.buscarSaldos { saldos = it; concluir() }

        val (inicioAtual, fimAtual) = DateUtils.periodoMes(mes.ano, mes.mes)
        val inicioReceitas = inicioControle?.takeIf { it < mes }
            ?.let { DateUtils.periodoMes(it.ano, it.mes).first } ?: inicioAtual
        receitaRepository.buscarDoPeriodo(inicioReceitas, fimAtual) { receitas = it; concluir() }
        ressarcimentoRepository.buscarDoPeriodo(inicioAtual, fimAtual) { ressarcimentos = it; concluir() }

        contaCorrenteRepository.buscarRegistrosDesde(mes.ano - 1) { registros = it; concluir() }

        // Do início do mês anterior ao fim do 13º mês: cobre as faturas dos
        // próximos 12 meses em qualquer ciclo.
        val inicioFuturo = DateUtils.periodoMes(mes.anterior().ano, mes.anterior().mes).first
        val fimFuturo = mes.mais(13).let { DateUtils.periodoMes(it.ano, it.mes).second }
        repository.buscarDespesasDoPeriodo(inicioFuturo, fimFuturo, null) { futuras = it; concluir() }

        repository.buscarDespesasRecorrentes { recorrentes = it; concluir() }
    }

    private fun montarMesAtual(
        mes: MesRef,
        hoje: LocalDate,
        classificacoes: List<Classificacao>,
        fontes: List<Fonte>,
        historico: HistoricoCiclos,
        doMes: List<Despesa>,
        plano: Planejamento?,
        inicioControle: MesRef?,
        saldos: Map<String, Double>,
        receitas: List<Receita>,
        registros: List<RegistroFechamento>,
        futuras: List<Despesa>,
        recorrentes: List<DespesaRecorrente>,
        ressarcimentos: List<Ressarcimento>
    ) {
        // Crédito das receitas e ressarcimentos do mês em aberto: ainda não
        // estão no saldo (o fechamento soma os dois em creditoReceitas).
        val receitasDoMes = receitas.filter { MesRef.deMillis(it.data) == mes }
        val ressarcimentosDoMes = ressarcimentos.filter { MesRef.deMillis(it.data) == mes }
        val creditos = (
            receitasDoMes
                .filter { it.classificacaoTributosId != null }
                .map { it.classificacaoTributosId!! to it.valorTributos } +
                ressarcimentosDoMes.map { it.classificacaoId to it.valor }
            )
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, valores) -> Math.round(valores.sum() * 100) / 100.0 }
        val ressarcimentosPor = ressarcimentosDoMes.groupBy { it.classificacaoId }
        fun podeRessarcir(c: Classificacao) = c.tipoEfetivo == TipoClassificacao.RESSARCIVEL

        val metas = PainelMetas.montarMetas(classificacoes, doMes, mes) {
            PainelMetas.escolherDisponivel(TipoMes.ATUAL, it, saldos[it.id], null, mes, creditos[it.id] ?: 0.0)
        }
        _metas.value = metas

        val agora = System.currentTimeMillis()
        val porId = metas.filter { it.classificacaoId != null }.associateBy { it.classificacaoId!! }

        _semPlanejamento.value = planejamentoLido && plano == null
        if (plano == null) {
            _painel.value = null
            _detalhes.value = classificacoes.associate { c ->
                c.id to DetalheMeta(
                    proximoPagamento = if (c.tipo == TipoClassificacao.PROVISAO)
                        PainelPlanejamento.proximoPagamento(futuras, c.id, agora) else null,
                    reverMeta = PainelPlanejamento.precisaRever(c, mes),
                    ressarcimentos = ressarcimentosPor[c.id].orEmpty(),
                    podeRessarcir = podeRessarcir(c)
                )
            }
            return
        }

        val situacoes = classificacoes.map { c ->
            val m = porId[c.id]
            SituacaoClassificacao(c, c.metaVigente(mes), m?.totalGasto ?: 0.0, m?.saldoDisponivel ?: 0.0)
        }
        val semClassificacao = metas.find { it.classificacaoId == null }?.totalGasto ?: 0.0
        val base = plano.baseLiquida
        val livre = PainelPlanejamento.calcularLivre(base, situacoes, semClassificacao)

        val ritmo = inicioControle?.let {
            PainelPlanejamento.calcularRitmo(
                hoje, it, classificacoes, registros,
                situacoes.associate { s -> s.classificacao.id to s.gasto }
            )
        }

        val lancamentos = PainelPlanejamento.lancamentosFuturos(mes, futuras, recorrentes, fontes, historico)
        val reservado = situacoes
            .filter { it.tipo == TipoClassificacao.PROVISAO }
            .associate { it.classificacao.id to (it.disponivel - it.gasto) }
        val projecao = PainelPlanejamento.projetar(
            mes, base, classificacoes, lancamentos, reservado, PainelPlanejamento.creditoEstimado(plano)
        )

        _painel.value = PainelMes(
            baseLiquida = base,
            livre = livre,
            ritmo = ritmo,
            projecao = projecao,
            recebidoLiquido = PainelPlanejamento.liquidoRecebido(receitas, mes),
            reserva = inicioControle?.let {
                PainelPlanejamento.calcularReserva(plano.reservaInicial, it, mes, base, receitas)
            },
            inicioControle = inicioControle
        )
        _detalhes.value = classificacoes.associate { c ->
            c.id to DetalheMeta(
                ritmo = ritmo?.porClassificacao?.get(c.id),
                proximoPagamento = if (c.tipoEfetivo == TipoClassificacao.PROVISAO)
                    PainelPlanejamento.proximoPagamento(futuras, c.id, agora) else null,
                reverMeta = PainelPlanejamento.precisaRever(c, mes),
                ressarcimentos = ressarcimentosPor[c.id].orEmpty(),
                podeRessarcir = podeRessarcir(c)
            )
        }
    }
}
