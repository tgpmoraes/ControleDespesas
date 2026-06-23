package com.tgpmoraes.controledespesas.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.ui.viewmodel.ConsolidadoViewModel

@Composable
fun ConsolidadoFontesScreen(
    ano: Int,
    mes: Int,
    onVoltar: () -> Unit,
    onVerDespesasFonte: (ano: Int, mes: Int, fonteId: String?) -> Unit,
    viewModel: ConsolidadoViewModel = viewModel()
) {

    val despesas by viewModel.despesas.collectAsState()

    LaunchedEffect(ano, mes) {
        viewModel.carregarConsolidado(ano, mes)
    }

    val totalMes = viewModel.calcularTotalMes()
    val consolidado = viewModel.calcularConsolidadoPorFonte(ano, mes)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {

        // 🔙 Botão voltar
        TextButton(onClick = onVoltar) {
            Text("← Voltar")
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 💰 Total do mês
        Text(
            text = "Total do mês",
            style = MaterialTheme.typography.titleMedium
        )

        Text(
            text = "R$ %.2f".format(totalMes),
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(24.dp))

        // 📊 Lista por fonte
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            items(consolidado) { item ->

                val percentual =
                    if (totalMes > 0)
                        (item.total / totalMes) * 100
                    else 0.0

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onVerDespesasFonte(
                                ano,
                                mes,
                                item.fonteId
                            )
                        },
                    elevation = CardDefaults.cardElevation(4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {

                        // Nome da fonte
                        Text(
                            text = item.nomeFonte,
                            style = MaterialTheme.typography.titleMedium
                        )

                        // Ciclo (se existir)
                        item.cicloDescricao?.let {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "R$ %.2f".format(item.total),
                                style = MaterialTheme.typography.bodyLarge
                            )

                            Text(
                                text = "%.1f%%".format(percentual),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}
