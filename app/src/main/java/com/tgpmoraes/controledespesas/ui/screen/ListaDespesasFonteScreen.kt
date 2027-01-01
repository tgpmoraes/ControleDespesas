package com.tgpmoraes.controledespesas.ui.screen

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.MesRef
import com.tgpmoraes.controledespesas.domain.util.ValorUtils.formatarMoeda
import com.tgpmoraes.controledespesas.ui.viewmodel.ListaDespesasFonteViewModel
import java.time.format.DateTimeFormatter

private val formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun ListaDespesasFonteScreen(
    ano: Int,
    mes: Int,
    fonteId: String?,
    onEditar: (Despesa) -> Unit,
    onVoltar: () -> Unit,
    viewModel: ListaDespesasFonteViewModel = viewModel()
) {

    val despesas by viewModel.despesas.collectAsState()
    val nomes by viewModel.nomesClassificacao.collectAsState()
    val nomeFonte by viewModel.nomeFonte.collectAsState()

    // Recarrega ao voltar da edição (a tela é recriada).
    LaunchedEffect(ano, mes, fonteId) {
        viewModel.carregarDespesas(ano, mes, fonteId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {

        Button(onClick = onVoltar) {
            Text("Voltar")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = nomeFonte ?: "Despesas da fonte",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "${MesRef(ano, mes).rotulo()} · ${despesas.size} " +
                (if (despesas.size == 1) "despesa" else "despesas") +
                " · ${formatarMoeda(despesas.sumOf { it.valor })}",
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(despesas, key = { it.id }) { despesa ->
                val classificacao = despesa.classificacaoId?.let { nomes[it] }
                    ?: despesa.classificacaoNome?.takeIf { it.isNotBlank() }
                    ?: "Sem classificação"

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .clickable { onEditar(despesa) }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = despesa.descricao,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatarMoeda(despesa.valor),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        Text(
                            text = classificacao,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = DateUtils.dataLocal(despesa.data).format(formatoData) +
                                    (if (despesa.totalParcelas > 1)
                                        " · parcela ${despesa.parcelaAtual}/${despesa.totalParcelas}" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onEditar(despesa) }) {
                                Text("Editar")
                            }
                        }
                    }
                }
            }
        }
    }
}
