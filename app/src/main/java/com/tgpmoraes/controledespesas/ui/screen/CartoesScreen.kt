package com.tgpmoraes.controledespesas.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.domain.ciclos.AlcanceMudanca
import com.tgpmoraes.controledespesas.domain.ciclos.Fatura
import com.tgpmoraes.controledespesas.domain.util.MesRef
import com.tgpmoraes.controledespesas.ui.components.SeletorOpcoes
import com.tgpmoraes.controledespesas.ui.components.TextoErro
import com.tgpmoraes.controledespesas.ui.viewmodel.CartoesViewModel
import com.tgpmoraes.controledespesas.ui.viewmodel.SituacaoFechamento
import java.time.format.DateTimeFormatter

private val formatoDia = DateTimeFormatter.ofPattern("dd/MM")

/** "Fatura de dezembro: 05/11 a 04/12". */
fun descreverFatura(f: Fatura): String =
    "Fatura de ${f.mes.nomeDoMes()}: " +
        "${f.inicio.format(formatoDia)} a ${f.ultimoDia.format(formatoDia)}"

@Composable
fun CartoesScreen(
    onVoltar: () -> Unit,
    viewModel: CartoesViewModel = viewModel()
) {
    var selecionadaId by remember { mutableStateOf<String?>(null) }
    var editandoMes by remember { mutableStateOf<MesRef?>(null) }

    val cartoes = viewModel.cartoes.value
    val selecionada = cartoes.find { it.id == selecionadaId }

    BackHandler {
        if (selecionadaId != null) selecionadaId = null else onVoltar()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = { if (selecionadaId != null) selecionadaId = null else onVoltar() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Voltar") }

        Text(selecionada?.nome ?: "Cartões", style = MaterialTheme.typography.headlineMedium)

        viewModel.mensagem.value?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        val pendentes = viewModel.recalculoPendente.value
        if (pendentes.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "Saldos desatualizados em ${pendentes.joinToString { it.rotulo() }} até recalcular.",
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    TextButton(
                        onClick = { viewModel.recalcularSaldos() },
                        enabled = !viewModel.recalculando.value
                    ) { Text(if (viewModel.recalculando.value) "Recalculando..." else "Recalcular saldos") }
                }
            }
        }

        if (!viewModel.carregado.value) {
            Text("Carregando...")
        } else if (selecionada == null) {
            if (cartoes.isEmpty()) Text("Nenhuma fonte com dia de início de ciclo.")
            cartoes.forEach { fonte ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selecionadaId = fonte.id }
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(fonte.nome, style = MaterialTheme.typography.titleMedium)
                        Text(
                            descreverFatura(viewModel.fatura(fonte, viewModel.mesAtual)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        } else {
            Text(
                "Toque em um mês para mudar o primeiro dia da próxima fatura. " +
                    "Isso muda a fatura do mês e a do mês seguinte.",
                style = MaterialTheme.typography.bodySmall
            )
            viewModel.mesesExibidos().forEach { mes ->
                val atual = mes == viewModel.mesAtual
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editandoMes = mes },
                    colors = if (atual) CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ) else CardDefaults.cardColors()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(descreverFatura(viewModel.fatura(selecionada, mes)), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Primeiro dia da próxima fatura: ${viewModel.diaVigente(selecionada, mes)}" +
                                when (viewModel.situacao(mes)) {
                                    SituacaoFechamento.FECHADO_COM_REGISTRO -> " · mês fechado"
                                    SituacaoFechamento.FECHADO_SEM_REGISTRO -> " · fechado sem histórico"
                                    SituacaoFechamento.ABERTO -> if (atual) " · mês atual" else ""
                                },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }

    val mes = editandoMes
    if (selecionada != null && mes != null) {
        DialogoMudancaCiclo(
            fonte = selecionada,
            mes = mes,
            viewModel = viewModel,
            onFechar = { editandoMes = null }
        )
    }
}

@Composable
private fun DialogoMudancaCiclo(
    fonte: Fonte,
    mes: MesRef,
    viewModel: CartoesViewModel,
    onFechar: () -> Unit
) {
    var dia by remember { mutableStateOf(viewModel.diaVigente(fonte, mes)) }
    var alcance by remember { mutableStateOf(AlcanceMudanca.SO_ESTE_MES) }
    val previa = viewModel.previa(fonte, mes, dia, alcance)

    AlertDialog(
        onDismissRequest = onFechar,
        title = { Text("Fatura de ${mes.nomeDoMes()}/${mes.ano}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SeletorOpcoes(
                    rotulo = "Primeiro dia da próxima fatura",
                    opcoes = (1..31).toList(),
                    selecionada = dia,
                    texto = { it.toString() },
                    onSelecionar = { dia = it }
                )
                if (dia > 28) {
                    Text(
                        "Nos meses com menos dias, vale o último dia do mês.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Text("Alcance da mudança", style = MaterialTheme.typography.titleSmall)
                listOf(
                    AlcanceMudanca.SO_ESTE_MES to "Só este mês",
                    AlcanceMudanca.DESTE_MES_EM_DIANTE to "Deste mês em diante"
                ).forEach { (opcao, rotulo) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = alcance == opcao, onClick = { alcance = opcao })
                    ) {
                        RadioButton(selected = alcance == opcao, onClick = { alcance = opcao })
                        Text(rotulo)
                    }
                }

                Text("Como fica", style = MaterialTheme.typography.titleSmall)
                Text(descreverFatura(previa.faturaDepois), style = MaterialTheme.typography.bodyMedium)
                Text(descreverFatura(previa.seguinteDepois), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Antes: ${previa.faturaAntes.inicio.format(formatoDia)} a ${previa.faturaAntes.ultimoDia.format(formatoDia)} e " +
                        "${previa.seguinteAntes.inicio.format(formatoDia)} a ${previa.seguinteAntes.ultimoDia.format(formatoDia)}",
                    style = MaterialTheme.typography.bodySmall
                )

                if (previa.mesesParaRecalcular.isNotEmpty()) {
                    TextoErro(
                        "${previa.mesesParaRecalcular.joinToString { it.rotulo() }} já foi fechado: " +
                            "os saldos ficam desatualizados até recalcular, o que você poderá fazer logo após salvar."
                    )
                }
                if (previa.algumFechadoSemRegistro) {
                    TextoErro(
                        "Mês fechado pela versão antiga, sem histórico: o período muda nas listas, " +
                            "mas o saldo não será recalculado."
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { viewModel.salvar(fonte, previa, onFechar) },
                enabled = !viewModel.salvando.value && previa.mudanca.ciclos.isNotEmpty()
            ) { Text(if (viewModel.salvando.value) "Salvando..." else "Salvar") }
        },
        dismissButton = { TextButton(onClick = onFechar) { Text("Cancelar") } }
    )
}
