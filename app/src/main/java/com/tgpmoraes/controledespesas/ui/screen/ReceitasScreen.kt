package com.tgpmoraes.controledespesas.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.Receita
import com.tgpmoraes.controledespesas.domain.planejamento.Tributos
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import com.tgpmoraes.controledespesas.domain.util.ValorUtils
import com.tgpmoraes.controledespesas.domain.util.ValorUtils.formatarMoeda
import com.tgpmoraes.controledespesas.ui.components.TextoErro
import com.tgpmoraes.controledespesas.ui.viewmodel.ReceitasViewModel
import java.time.format.DateTimeFormatter

@Composable
fun ReceitasScreen(
    ano: Int,
    mes: Int, // 1..12
    onVoltar: () -> Unit,
    viewModel: ReceitasViewModel = viewModel()
) {
    // O seletor usa mês de 0 a 11.
    var mesSelecionado by remember { mutableStateOf(mes - 1) }
    var anoSelecionado by remember { mutableStateOf(ano) }
    val mesRef = MesRef(anoSelecionado, mesSelecionado + 1)

    var editando by remember { mutableStateOf<Receita?>(null) }
    var paraExcluir by remember { mutableStateOf<Receita?>(null) }

    LaunchedEffect(mesRef) { viewModel.carregar(mesRef) }

    val receitas = viewModel.receitas.value
    val planejamento = viewModel.planejamento.value
    val mensagem = viewModel.mensagem.value

    val form = editando
    if (form != null) {
        BackHandler { editando = null }
        FormularioReceita(
            receita = form,
            planejamento = planejamento,
            nomeClassificacaoTributos = viewModel.classificacoes.value
                .find { it.id == (form.classificacaoTributosId ?: planejamento?.classificacaoTributosId) }
                ?.nome,
            onCancelar = { editando = null },
            onSalvar = { viewModel.salvar(it) { editando = null } }
        )
        return
    }

    BackHandler(onBack = onVoltar)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Button(onClick = onVoltar, modifier = Modifier.fillMaxWidth()) { Text("Voltar") }
        Spacer(Modifier.height(12.dp))

        SeletorMesAno(
            mes = mesSelecionado,
            ano = anoSelecionado,
            onMesChange = { mesSelecionado = it },
            onAnoChange = { anoSelecionado = it }
        )
        Spacer(Modifier.height(12.dp))

        Text("Receitas", style = MaterialTheme.typography.headlineMedium)
        val totais = viewModel.totais()
        Card(modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)) {
            Column(Modifier.padding(16.dp)) {
                LinhaValor("Total bruto", totais.bruto)
                LinhaValor("Tributos separados", totais.tributos)
                LinhaValor("Líquido", totais.liquido, destaque = true)
            }
        }

        if (viewModel.mesFechado.value) {
            Text(
                "Mês já fechado: lançar, editar ou excluir receitas aqui muda o " +
                    "crédito de tributos, e os saldos precisam ser recalculados.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (viewModel.recalculoPendente.value) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextoErro("Saldos desatualizados.", Modifier.weight(1f))
                TextButton(
                    onClick = { viewModel.recalcularSaldos() },
                    enabled = !viewModel.recalculando.value
                ) {
                    Text(if (viewModel.recalculando.value) "Recalculando..." else "Recalcular saldos")
                }
            }
        }
        mensagem?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(receitas, key = { it.id }) { receita ->
                ItemReceita(
                    receita = receita,
                    onEditar = { editando = receita },
                    onExcluir = { paraExcluir = receita }
                )
            }
        }

        Button(
            onClick = {
                // Nova receita: hoje, se o mês exibido for o atual; senão, dia 1º.
                val hoje = java.time.LocalDate.now()
                val data = if (MesRef.de(hoje) == mesRef) hoje
                else java.time.LocalDate.of(mesRef.ano, mesRef.mes, 1)
                editando = Receita(data = DateUtils.inicioDoDia(data))
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Nova receita") }
    }

    paraExcluir?.let { receita ->
        AlertDialog(
            onDismissRequest = { paraExcluir = null },
            title = { Text("Confirmar exclusão") },
            text = { Text("Excluir a receita \"${receita.descricao}\" de ${formatarMoeda(receita.valorBruto)}?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.excluir(receita)
                    paraExcluir = null
                }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { paraExcluir = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun LinhaValor(rotulo: String, valor: Double, destaque: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(rotulo, style = if (destaque) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
        Text(formatarMoeda(valor), style = if (destaque) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
    }
}

private val formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
private fun ItemReceita(receita: Receita, onEditar: () -> Unit, onExcluir: () -> Unit) {
    Column(Modifier
        .fillMaxWidth()
        .padding(vertical = 8.dp)) {
        Text(receita.descricao.ifBlank { "(sem descrição)" }, style = MaterialTheme.typography.titleSmall)
        Text(
            "${receita.pessoa.ifBlank { "—" }} · ${DateUtils.dataLocal(receita.data).format(formatoData)}",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            "Bruto ${formatarMoeda(receita.valorBruto)} · tributos " +
                "${formatarMoeda(receita.valorTributos)} (${ValorUtils.formatarPercentual(receita.percentualTributos)}%) · " +
                "líquido ${formatarMoeda(receita.valorLiquido)}",
            style = MaterialTheme.typography.bodySmall
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onEditar) { Text("Editar") }
            TextButton(onClick = onExcluir) { Text("Excluir") }
        }
    }
    HorizontalDivider()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormularioReceita(
    receita: Receita,
    planejamento: Planejamento?,
    nomeClassificacaoTributos: String?,
    onCancelar: () -> Unit,
    onSalvar: (Receita) -> Unit
) {
    val nova = receita.id.isBlank()
    var descricao by remember { mutableStateOf(receita.descricao) }
    var pessoa by remember { mutableStateOf(receita.pessoa) }
    var valor by remember { mutableStateOf(if (nova) "" else ValorUtils.formatarValor(receita.valorBruto)) }
    var percentual by remember {
        mutableStateOf(if (nova) "" else ValorUtils.formatarPercentual(receita.percentualTributos))
    }
    var data by remember { mutableStateOf(receita.data) }
    var erro by remember { mutableStateOf<String?>(null) }
    var escolhendoPessoa by remember { mutableStateOf(false) }
    var escolhendoData by remember { mutableStateOf(false) }

    val rendas = planejamento?.rendas.orEmpty()
    val bruto = ValorUtils.lerValor(valor)
    val pct = ValorUtils.lerPercentual(percentual)
    val separacao = if (bruto != null && pct != null) Tributos.separar(bruto, pct) else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(if (nova) "Nova receita" else "Editar receita", style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = descricao,
            onValueChange = { descricao = it },
            label = { Text("Descrição") },
            modifier = Modifier.fillMaxWidth()
        )

        // Pessoa: texto livre, com as pessoas do planejamento como atalho.
        Column {
            OutlinedTextField(
                value = pessoa,
                onValueChange = { pessoa = it },
                label = { Text("Pessoa") },
                singleLine = true,
                trailingIcon = if (rendas.isNotEmpty()) {
                    { TextButton(onClick = { escolhendoPessoa = true }) { Text("Escolher") } }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(expanded = escolhendoPessoa, onDismissRequest = { escolhendoPessoa = false }) {
                rendas.forEach { renda ->
                    DropdownMenuItem(
                        text = { Text("${renda.pessoa} (${ValorUtils.formatarPercentual(renda.percentualTributos)}%)") },
                        onClick = {
                            pessoa = renda.pessoa
                            // Preenche com o padrão da pessoa; continua editável.
                            percentual = ValorUtils.formatarPercentual(renda.percentualTributos)
                            escolhendoPessoa = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = valor,
            onValueChange = { valor = it; erro = null },
            label = { Text("Valor bruto") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = percentual,
            onValueChange = { percentual = it; erro = null },
            label = { Text("Tributos (%)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                if (separacao != null) {
                    Text("Separar para tributos: ${formatarMoeda(separacao.valorTributos)}")
                    Text("Sobra: ${formatarMoeda(separacao.valorLiquido)}", style = MaterialTheme.typography.titleMedium)
                    if (separacao.valorTributos > 0) {
                        Text(
                            "Vai para: ${nomeClassificacaoTributos ?: "classificação de tributos não definida"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else {
                    Text("Informe o valor e o percentual para ver quanto separar.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        OutlinedButton(onClick = { escolhendoData = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Data: ${DateUtils.dataLocal(data).format(formatoData)}")
        }

        erro?.let { TextoErro(it) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancelar, modifier = Modifier.weight(1f)) { Text("Cancelar") }
            Button(
                onClick = {
                    val b = bruto
                    val p = pct
                    if (b == null) {
                        erro = "Informe um valor bruto maior que zero (ex.: 1.234,56)."
                        return@Button
                    }
                    if (p == null) {
                        erro = "Informe o percentual de tributos, de 0 a 100."
                        return@Button
                    }
                    val s = Tributos.separar(b, p)
                    val classificacaoId = if (s.valorTributos > 0)
                        receita.classificacaoTributosId ?: planejamento?.classificacaoTributosId
                    else null
                    if (s.valorTributos > 0 && classificacaoId == null) {
                        erro = "Defina a classificação de tributos no Planejamento antes de lançar receita com tributos."
                        return@Button
                    }
                    onSalvar(
                        receita.copy(
                            descricao = descricao.trim(),
                            pessoa = pessoa.trim(),
                            valorBruto = b,
                            data = data,
                            percentualTributos = p,
                            valorTributos = s.valorTributos,
                            classificacaoTributosId = classificacaoId,
                            criadaEm = if (nova) System.currentTimeMillis() else receita.criadaEm
                        )
                    )
                },
                modifier = Modifier.weight(1f)
            ) { Text("Salvar") }
        }
    }

    if (escolhendoData) {
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = DateUtils.millisLocalParaDataDoSeletor(data)
        )
        DatePickerDialog(
            onDismissRequest = { escolhendoData = false },
            confirmButton = {
                TextButton(onClick = {
                    estado.selectedDateMillis?.let { data = DateUtils.dataDoSeletorParaMillisLocal(it) }
                    escolhendoData = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { escolhendoData = false }) { Text("Cancelar") } }
        ) {
            DatePicker(state = estado)
        }
    }
}
