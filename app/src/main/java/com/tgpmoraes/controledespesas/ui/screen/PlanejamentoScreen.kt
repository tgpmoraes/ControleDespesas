package com.tgpmoraes.controledespesas.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.data.model.AjusteMeta
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.RendaBase
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao
import com.tgpmoraes.controledespesas.domain.util.MesRef
import com.tgpmoraes.controledespesas.domain.util.ValorUtils
import com.tgpmoraes.controledespesas.domain.util.ValorUtils.formatarMoeda
import com.tgpmoraes.controledespesas.ui.components.SeletorOpcoes
import com.tgpmoraes.controledespesas.ui.components.TextoErro
import com.tgpmoraes.controledespesas.ui.viewmodel.PlanejamentoViewModel

private const val AVISO_FECHAMENTO =
    "A meta é creditada no fechamento do dia 1º, às 3h30. Para valer já no " +
        "mês seguinte, salve a mudança antes disso."

@Composable
fun PlanejamentoScreen(
    onVoltar: () -> Unit,
    viewModel: PlanejamentoViewModel = viewModel()
) {
    BackHandler(onBack = onVoltar)
    var editandoClassificacao by remember { mutableStateOf<Classificacao?>(null) }
    val classificacoes = viewModel.classificacoes.value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(onClick = onVoltar, modifier = Modifier.fillMaxWidth()) { Text("Voltar") }
        Text("Planejamento", style = MaterialTheme.typography.headlineMedium)
        viewModel.mensagem.value?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        if (viewModel.carregado.value) {
            FormularioPlanejamento(
                inicial = viewModel.planejamento.value,
                classificacoes = classificacoes,
                onSalvar = { viewModel.salvarPlanejamento(it) }
            )
        } else {
            Text("Carregando...")
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider()
        Text("Classificações", style = MaterialTheme.typography.titleLarge)
        Text(AVISO_FECHAMENTO, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        classificacoes.forEach { c ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editandoClassificacao = c }
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(c.nome, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${c.tipo?.rotulo ?: "A definir (calculada como variável)"} · meta ${formatarMoeda(c.metaMensal)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    c.ajustesMeta.sortedBy { it.aPartirDe }.forEach {
                        Text(
                            "A partir de ${MesRef.ler(it.aPartirDe)?.rotulo() ?: it.aPartirDe}: ${formatarMoeda(it.valor)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    c.revisarEm?.let {
                        Text("Rever em ${MesRef.ler(it)?.rotulo() ?: it}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    editandoClassificacao?.let { c ->
        DialogoClassificacao(
            classificacao = c,
            onCancelar = { editandoClassificacao = null },
            onSalvar = {
                viewModel.salvarClassificacao(it)
                editandoClassificacao = null
            }
        )
    }
}

/** Linha editável de renda: textos crus até salvar. */
private class RendaEditavel(pessoa: String, valor: String, percentual: String) {
    var pessoa by mutableStateOf(pessoa)
    var valor by mutableStateOf(valor)
    var percentual by mutableStateOf(percentual)
}

@Composable
private fun FormularioPlanejamento(
    inicial: Planejamento?,
    classificacoes: List<Classificacao>,
    onSalvar: (Planejamento) -> Unit
) {
    val rendas = remember(inicial) {
        mutableStateListOf<RendaEditavel>().apply {
            inicial?.rendas?.forEach {
                add(
                    RendaEditavel(
                        it.pessoa,
                        ValorUtils.formatarValor(it.valorBaseBruto),
                        ValorUtils.formatarPercentual(it.percentualTributos)
                    )
                )
            }
        }
    }
    var tributosId by remember(inicial) { mutableStateOf(inicial?.classificacaoTributosId) }
    var inicio by remember(inicial) {
        mutableStateOf(MesRef.ler(inicial?.inicioControle)?.rotulo() ?: "")
    }
    var reserva by remember(inicial) {
        mutableStateOf(inicial?.let { ValorUtils.formatarValor(it.reservaInicial) } ?: "")
    }
    var erro by remember { mutableStateOf<String?>(null) }

    if (inicial == null) {
        Text(
            "Planejamento ainda não preenchido. Informe as rendas, a classificação " +
                "de tributos e o início do controle para o painel mostrar o livre do mês, " +
                "o ritmo do ano e os próximos meses.",
            style = MaterialTheme.typography.bodyMedium
        )
    }

    Text("Rendas base (estimativa conservadora do mês)", style = MaterialTheme.typography.titleMedium)
    rendas.forEachIndexed { indice, renda ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = renda.pessoa,
                    onValueChange = { renda.pessoa = it },
                    label = { Text("Pessoa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renda.valor,
                        onValueChange = { renda.valor = it },
                        label = { Text("Valor base bruto") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = renda.percentual,
                        onValueChange = { renda.percentual = it },
                        label = { Text("Tributos %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                }
                TextButton(onClick = { rendas.removeAt(indice) }) { Text("Remover") }
            }
        }
    }
    OutlinedButton(onClick = { rendas.add(RendaEditavel("", "", "0")) }) { Text("Adicionar renda") }

    SeletorOpcoes(
        rotulo = "Classificação que recebe a provisão de tributos",
        opcoes = listOf<Classificacao?>(null) + classificacoes,
        selecionada = classificacoes.find { it.id == tributosId },
        texto = { it?.nome ?: "Nenhuma" },
        onSelecionar = { tributosId = it?.id },
        modifier = Modifier.fillMaxWidth(),
        textoVazio = "Nenhuma"
    )
    OutlinedTextField(
        value = inicio,
        onValueChange = { inicio = it; erro = null },
        label = { Text("Início do controle (MM/AAAA)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = reserva,
        onValueChange = { reserva = it; erro = null },
        label = { Text("Reserva inicial para meses fracos") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    erro?.let { TextoErro(it) }

    Button(
        onClick = {
            val lidas = mutableListOf<RendaBase>()
            for (r in rendas) {
                val valor = ValorUtils.lerValorOuZero(r.valor)
                val pct = ValorUtils.lerPercentual(r.percentual)
                if (r.pessoa.isBlank() || valor == null || pct == null) {
                    erro = "Confira as rendas: pessoa, valor (ex.: 8.000,00) e percentual de 0 a 100."
                    return@Button
                }
                lidas += RendaBase(r.pessoa.trim(), valor, pct)
            }
            val mesInicio = if (inicio.isBlank()) null else MesRef.lerDigitado(inicio) ?: run {
                erro = "Início do controle inválido. Use MM/AAAA, por exemplo 01/2027."
                return@Button
            }
            val valorReserva = if (reserva.isBlank()) 0.0 else ValorUtils.lerValorOuZero(reserva) ?: run {
                erro = "Reserva inicial inválida."
                return@Button
            }
            onSalvar(
                Planejamento(
                    rendas = lidas,
                    classificacaoTributosId = tributosId,
                    inicioControle = mesInicio?.formatar(),
                    reservaInicial = valorReserva
                )
            )
        },
        modifier = Modifier.fillMaxWidth()
    ) { Text("Salvar planejamento") }
}

@Composable
private fun DialogoClassificacao(
    classificacao: Classificacao,
    onCancelar: () -> Unit,
    onSalvar: (Classificacao) -> Unit
) {
    var tipo by remember { mutableStateOf(classificacao.tipo) }
    var meta by remember { mutableStateOf(ValorUtils.formatarValor(classificacao.metaMensal)) }
    val ajustes = remember {
        mutableStateListOf<Pair<String, String>>().apply {
            classificacao.ajustesMeta.sortedBy { it.aPartirDe }.forEach {
                add((MesRef.ler(it.aPartirDe)?.rotulo() ?: it.aPartirDe) to ValorUtils.formatarValor(it.valor))
            }
        }
    }
    var revisar by remember { mutableStateOf(MesRef.ler(classificacao.revisarEm)?.rotulo() ?: "") }
    var erro by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(classificacao.nome) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SeletorOpcoes(
                    rotulo = "Tipo",
                    opcoes = listOf<TipoClassificacao?>(null) + TipoClassificacao.entries,
                    selecionada = tipo,
                    texto = { it?.rotulo ?: "A definir" },
                    onSelecionar = { tipo = it },
                    textoVazio = "A definir"
                )
                OutlinedTextField(
                    value = meta,
                    onValueChange = { meta = it; erro = null },
                    label = { Text("Meta mensal") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                Text("Ajustes futuros da meta", style = MaterialTheme.typography.titleSmall)
                ajustes.forEachIndexed { i, (mes, valor) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = mes,
                            onValueChange = { ajustes[i] = it to valor; erro = null },
                            label = { Text("A partir de") },
                            placeholder = { Text("MM/AAAA") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = valor,
                            onValueChange = { ajustes[i] = mes to it; erro = null },
                            label = { Text("Meta") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { ajustes.removeAt(i) }) { Text("X") }
                    }
                }
                TextButton(onClick = { ajustes.add("" to "") }) { Text("Adicionar ajuste") }
                OutlinedTextField(
                    value = revisar,
                    onValueChange = { revisar = it; erro = null },
                    label = { Text("Rever a meta em (MM/AAAA)") },
                    singleLine = true
                )
                Text(AVISO_FECHAMENTO, style = MaterialTheme.typography.bodySmall)
                erro?.let { TextoErro(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val valorMeta = ValorUtils.lerValorOuZero(meta) ?: run {
                    erro = "Meta inválida."
                    return@TextButton
                }
                val lidos = mutableListOf<AjusteMeta>()
                for ((mes, valor) in ajustes) {
                    val m = MesRef.lerDigitado(mes)
                    val v = ValorUtils.lerValorOuZero(valor)
                    if (m == null || v == null) {
                        erro = "Confira os ajustes: mês MM/AAAA e valor."
                        return@TextButton
                    }
                    lidos += AjusteMeta(m.formatar(), v)
                }
                if (lidos.map { it.aPartirDe }.toSet().size != lidos.size) {
                    erro = "Há dois ajustes para o mesmo mês."
                    return@TextButton
                }
                val mesRevisao = if (revisar.isBlank()) null else MesRef.lerDigitado(revisar) ?: run {
                    erro = "Mês de revisão inválido."
                    return@TextButton
                }
                onSalvar(
                    classificacao.copy(
                        tipo = tipo,
                        metaMensal = valorMeta,
                        ajustesMeta = lidos,
                        revisarEm = mesRevisao?.formatar()
                    )
                )
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}
