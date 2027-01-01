package com.tgpmoraes.controledespesas.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao
import com.tgpmoraes.controledespesas.domain.metas.FiltroClassificacao
import com.tgpmoraes.controledespesas.domain.planejamento.LinhaConta
import com.tgpmoraes.controledespesas.domain.planejamento.MesProjetado
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.ValorUtils
import com.tgpmoraes.controledespesas.domain.util.ValorUtils.formatarMoeda
import com.tgpmoraes.controledespesas.ui.components.MetaCard
import com.tgpmoraes.controledespesas.ui.components.TextoErro
import com.tgpmoraes.controledespesas.ui.viewmodel.DetalheMeta
import com.tgpmoraes.controledespesas.ui.viewmodel.DashboardMetasViewModel
import com.tgpmoraes.controledespesas.ui.viewmodel.PainelMes
import java.time.format.DateTimeFormatter
import java.util.Calendar

@Composable
fun DashboardMetasScreen(
    onNovaDespesa: () -> Unit,
    // mes de 1 a 12 (o seletor interno usa 0 a 11)
    onVerLista: (ano: Int, mes: Int, filtro: FiltroClassificacao) -> Unit,
    onVerConsolidado: (ano: Int, mes: Int) -> Unit,
    onVerReceitas: (ano: Int, mes: Int) -> Unit,
    onVerPlanejamento: () -> Unit,
    onVerCartoes: () -> Unit,
    viewModel: DashboardMetasViewModel = viewModel()
) {

    val metas by viewModel.metas
    val painel by viewModel.painel
    val detalhes by viewModel.detalhes
    val semPlanejamento by viewModel.semPlanejamento
    val erroRessarcimento by viewModel.erroRessarcimento
    var ressarcindoId by remember { mutableStateOf<String?>(null) }

    val hoje = remember { Calendar.getInstance() }
    var mesSelecionado by remember { mutableStateOf(hoje.get(Calendar.MONTH)) }
    var anoSelecionado by remember { mutableStateOf(hoje.get(Calendar.YEAR)) }

    LaunchedEffect(mesSelecionado, anoSelecionado) {
        viewModel.carregarMetasDoMes(
            ano = anoSelecionado,
            mes = mesSelecionado + 1
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {

        SeletorMesAno(
            mes = mesSelecionado,
            ano = anoSelecionado,
            onMesChange = { mesSelecionado = it },
            onAnoChange = { anoSelecionado = it }
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Resumo Mensal",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = {
                    onVerConsolidado(
                        anoSelecionado,
                        mesSelecionado + 1
                    )
                }
            ) {
                Icon(
                    imageVector = Icons.Default.PieChart,
                    contentDescription = "Consolidado por fontes"
                )
            }

            Box {
                var menuAberto by remember { mutableStateOf(false) }
                IconButton(onClick = { menuAberto = true }) {
                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Mais opções")
                }
                DropdownMenu(expanded = menuAberto, onDismissRequest = { menuAberto = false }) {
                    DropdownMenuItem(
                        text = { Text("Receitas") },
                        onClick = {
                            menuAberto = false
                            onVerReceitas(anoSelecionado, mesSelecionado + 1)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Planejamento") },
                        onClick = {
                            menuAberto = false
                            onVerPlanejamento()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Cartões") },
                        onClick = {
                            menuAberto = false
                            onVerCartoes()
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            if (semPlanejamento) {
                item { ConvitePlanejamento(onVerPlanejamento) }
            }
            painel?.let { p ->
                item { BlocoPlanejamento(p) }
            }
            items(metas) { meta ->
                MetaCard(
                    meta = meta,
                    detalhe = meta.classificacaoId?.let { detalhes[it] },
                    onRessarcir = { ressarcindoId = it.classificacaoId },
                    onClick = { clicada ->
                        onVerLista(
                            anoSelecionado,
                            mesSelecionado + 1, // navegação usa mês 1..12
                            clicada.classificacaoId?.let { FiltroClassificacao.Classificacao(it) }
                                ?: FiltroClassificacao.SemClassificacao
                        )
                    }
                )
            }

        }

        // Relido da lista a cada recomposição, para refletir o que foi lançado.
        ressarcindoId?.let { id ->
            metas.find { it.classificacaoId == id }?.let { meta ->
                DialogoRessarcimento(
                    meta = meta,
                    detalhe = detalhes[id],
                    erro = erroRessarcimento,
                    onRegistrar = { valor, descricao -> viewModel.registrarRessarcimento(id, valor, descricao) },
                    onExcluir = { viewModel.excluirRessarcimento(it) },
                    onFechar = {
                        viewModel.limparErroRessarcimento()
                        ressarcindoId = null
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = onNovaDespesa,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Nova despesa")
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                onVerLista(anoSelecionado, mesSelecionado + 1, FiltroClassificacao.Todas)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Ver despesas do mês")
        }
    }
}

@Composable
private fun ConvitePlanejamento(onVerPlanejamento: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Preencha o planejamento (rendas, tributos e início do controle) para ver " +
                    "quanto ainda dá para gastar, o ritmo do ano e os próximos meses.",
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(onClick = onVerPlanejamento) { Text("Preencher planejamento") }
        }
    }
}

/** Qual composição está aberta no diálogo. */
private enum class Detalhe { LIVRE, SOBRA, RITMO, PROXIMOS }

/** Bloco do topo do painel, no mês atual. */
@Composable
private fun BlocoPlanejamento(p: PainelMes) {
    var aberto by remember { mutableStateOf<Detalhe?>(null) }
    val corErro = MaterialTheme.colorScheme.error

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier
                .fillMaxWidth()
                .clickable { aberto = Detalhe.LIVRE }) {
                Text("Livre neste mês", style = MaterialTheme.typography.labelLarge)
                Text(
                    formatarMoeda(p.livre.livre),
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (p.livre.livre < 0) corErro else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Text(
                "Sobra prevista se cumprir as metas: ${formatarMoeda(p.livre.sobraPrevista)}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (p.livre.sobraPrevista < 0) corErro else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.clickable { aberto = Detalhe.SOBRA }
            )

            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            p.ritmo?.let { r ->
                val d = r.diferenca
                Column(Modifier.clickable { aberto = Detalhe.RITMO }) {
                    Text(
                        "Ritmo do ano: " + when {
                            d > 0 -> "${formatarMoeda(d)} abaixo do previsto"
                            d < 0 -> "${formatarMoeda(-d)} acima do previsto"
                            else -> "dentro do previsto"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (d < 0) corErro else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Gastos variáveis contados desde ${r.desde.rotulo()} " +
                            "(${r.mesesFechados.size} ${if (r.mesesFechados.size == 1) "mês fechado" else "meses fechados"} e o mês atual)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } ?: Text(
                if (p.inicioControle == null) "Informe o início do controle no planejamento para ver o ritmo do ano."
                else "O ritmo do ano começa a contar em ${p.inicioControle.rotulo()}.",
                style = MaterialTheme.typography.bodySmall
            )

            Text(
                "Recebido no mês: ${formatarMoeda(p.recebidoLiquido)} líquido, de ${formatarMoeda(p.baseLiquida)} previstos",
                style = MaterialTheme.typography.bodySmall
            )
            p.reserva?.let {
                Text(
                    "Reserva para meses fracos: ${formatarMoeda(it)} (informativo, não entra no livre)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (it < 0) corErro else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 4.dp))

            val apertado = p.projecao.maisApertado
            Column(Modifier.clickable { aberto = Detalhe.PROXIMOS }) {
                Text("Próximos 12 meses", style = MaterialTheme.typography.labelLarge)
                apertado?.let {
                    Text(
                        "Mês mais apertado: ${it.mes.rotulo()}, sobra ${formatarMoeda(it.sobra)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (it.sobra < 0) corErro else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                p.projecao.provisoes.forEach { prov ->
                    prov.primeiroNegativo?.let { mes ->
                        Text(
                            "${prov.nome}: a reserva fica negativa em ${mes.rotulo()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = corErro
                        )
                    }
                }
                Text("Toque para ver mês a mês", style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    when (aberto) {
        Detalhe.LIVRE -> DialogoComposicao(
            "Livre neste mês", p.livre.composicaoLivre, p.livre.livre,
            "Fixos contam a meta inteira, mesmo antes de pagos. Provisões contam o que é guardado no mês; " +
                "um pagamento coberto pela reserva não reduz o livre."
        ) { aberto = null }
        Detalhe.SOBRA -> DialogoComposicao(
            "Sobra prevista se cumprir as metas", p.livre.composicaoSobra, p.livre.sobraPrevista,
            "Igual ao livre, mas cada variável conta a meta inteira (ou o gasto, se já passou dela)."
        ) { aberto = null }
        Detalhe.RITMO -> DialogoRitmo(p) { aberto = null }
        Detalhe.PROXIMOS -> DialogoProximos(p) { aberto = null }
        null -> Unit
    }
}

@Composable
private fun LinhaValor(descricao: String, valor: Double, negrito: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            descricao,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (negrito) FontWeight.Bold else null,
            modifier = Modifier.weight(1f)
        )
        Text(
            formatarMoeda(valor),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (negrito) FontWeight.Bold else null,
            color = if (valor < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DialogoComposicao(
    titulo: String,
    linhas: List<LinhaConta>,
    total: Double,
    nota: String,
    onFechar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                linhas.forEach { LinhaValor(it.descricao, it.valor) }
                HorizontalDivider()
                LinhaValor("Total", total, negrito = true)
                Spacer(Modifier.height(8.dp))
                Text(nota, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onFechar) { Text("Fechar") } }
    )
}

@Composable
private fun DialogoRitmo(p: PainelMes, onFechar: () -> Unit) {
    val r = p.ritmo ?: return
    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text("Ritmo do ano") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinhaValor("Gasto nos variáveis", r.gasto)
                LinhaValor("Esperado pelas metas", r.esperado)
                LinhaValor("Diferença (positivo = abaixo)", r.diferenca, negrito = true)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Conta os meses fechados desde ${r.desde.rotulo()}" +
                        (if (r.mesesFechados.isEmpty()) " (nenhum ainda)" else ": ${r.mesesFechados.joinToString { it.rotulo() }}") +
                        ". No mês atual, a meta entra proporcional aos dias corridos. Como os cartões " +
                        "seguem o ciclo da fatura, essa proporção é aproximada.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = { TextButton(onClick = onFechar) { Text("Fechar") } }
    )
}

@Composable
private fun DialogoProximos(p: PainelMes, onFechar: () -> Unit) {
    var expandido by remember { mutableStateOf<MesProjetado?>(null) }
    val apertado = p.projecao.maisApertado
    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text("Próximos 12 meses") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Sobra = base líquida (${formatarMoeda(p.baseLiquida)}) menos o comprometido: em fixos e variáveis, " +
                        "o maior entre a meta e o já lançado (parcelas e recorrentes); nas provisões, a meta.",
                    style = MaterialTheme.typography.bodySmall
                )
                p.projecao.meses.forEach { m ->
                    val destaque = m == apertado
                    Column(Modifier
                        .fillMaxWidth()
                        .clickable { expandido = if (expandido == m) null else m }) {
                        LinhaValor(
                            "${m.mes.rotulo()}${if (destaque) " (mais apertado)" else ""}",
                            m.sobra,
                            negrito = destaque
                        )
                        if (expandido == m) {
                            m.linhas.filter { it.comprometido != 0.0 }.forEach { l ->
                                LinhaValor(
                                    "  ${l.nome}" + when (l.tipo) {
                                        TipoClassificacao.PROVISAO -> " (meta)"
                                        null -> ""
                                        else -> if (l.lancado > l.meta) " (lançado)" else " (meta)"
                                    },
                                    -l.comprometido
                                )
                            }
                        }
                    }
                }
                p.projecao.provisoes.forEach { prov ->
                    Spacer(Modifier.height(8.dp))
                    Text("Reserva de ${prov.nome}", style = MaterialTheme.typography.titleSmall)
                    LinhaValor("Hoje", prov.saldoAtual)
                    prov.saldos.forEach { (mes, saldo) -> LinhaValor("Fim de ${mes.rotulo()}", saldo) }
                    prov.primeiroNegativo?.let {
                        Text(
                            "Fica negativa em ${it.rotulo()}.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onFechar) { Text("Fechar") } }
    )
}

private val formatoDataCurta = DateTimeFormatter.ofPattern("dd/MM")

/**
 * Lança e lista os ressarcimentos do mês atual de uma classificação
 * ressarcível. O valor vem preenchido com o que falta receber.
 */
@Composable
private fun DialogoRessarcimento(
    meta: MetaResumo,
    detalhe: DetalheMeta?,
    erro: String?,
    onRegistrar: (valor: Double, descricao: String) -> Unit,
    onExcluir: (id: String) -> Unit,
    onFechar: () -> Unit
) {
    var valorTexto by remember(meta.aReceber) {
        mutableStateOf(if (meta.aReceber > 0) ValorUtils.formatarValor(meta.aReceber) else "")
    }
    var descricao by remember(meta.aReceber) { mutableStateOf("") }
    var valorInvalido by remember { mutableStateOf(false) }
    var excluindo by remember { mutableStateOf<String?>(null) }
    val lancados = detalhe?.ressarcimentos.orEmpty()

    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text("Ressarcimento: ${meta.classificacaoNome}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (meta.aReceber > 0) "Falta receber ${formatarMoeda(meta.aReceber)}." else "Nada a receber.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = valorTexto,
                    onValueChange = { valorTexto = it; valorInvalido = false },
                    label = { Text("Valor recebido") },
                    isError = valorInvalido,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                if (valorInvalido) TextoErro("Informe um valor maior que zero.")
                OutlinedTextField(
                    value = descricao,
                    onValueChange = { descricao = it },
                    label = { Text("Descrição (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Entra com a data de hoje e é somado ao saldo no fechamento deste mês.",
                    style = MaterialTheme.typography.bodySmall
                )
                erro?.let { TextoErro(it) }

                if (lancados.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Lançados neste mês", style = MaterialTheme.typography.titleSmall)
                    lancados.forEach { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                DateUtils.dataLocal(r.data).format(formatoDataCurta) + " " +
                                    formatarMoeda(r.valor) +
                                    (r.descricao.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (excluindo == r.id) {
                                TextButton(onClick = { excluindo = null; onExcluir(r.id) }) {
                                    Text("Confirmar", color = MaterialTheme.colorScheme.error)
                                }
                            } else {
                                TextButton(onClick = { excluindo = r.id }) { Text("Excluir") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val valor = ValorUtils.lerValor(valorTexto)
                if (valor == null) {
                    valorInvalido = true
                } else {
                    onRegistrar(valor, descricao)
                    valorTexto = ""
                    descricao = ""
                }
            }) { Text("Registrar") }
        },
        dismissButton = { TextButton(onClick = onFechar) { Text("Fechar") } }
    )
}
