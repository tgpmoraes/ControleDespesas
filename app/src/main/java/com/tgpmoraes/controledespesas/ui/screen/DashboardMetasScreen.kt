package com.tgpmoraes.controledespesas.ui.screen

import android.util.Log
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.ui.components.MetaCard
import com.tgpmoraes.controledespesas.ui.viewmodel.DashboardMetasViewModel
import java.time.Month
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

@Composable
fun DashboardMetasScreen(
    onNovaDespesa: () -> Unit,
    // mes de 1 a 12 (o seletor interno usa 0 a 11)
    onVerLista: (ano: Int, mes: Int, classificacao: String?) -> Unit,
    onVerConsolidado: (ano: Int, mes: Int) -> Unit,
    onVerReceitas: (ano: Int, mes: Int) -> Unit,
    onVerPlanejamento: () -> Unit,
    onVerCartoes: () -> Unit,
    viewModel: DashboardMetasViewModel = viewModel()
) {

    val metas by viewModel.metas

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
            items(metas) { meta ->
                MetaCard(
                    meta = meta,
                    onClick = { classificacao ->
                        onVerLista(
                            anoSelecionado,
                            mesSelecionado + 1, // navegação usa mês 1..12
                            classificacao
                        )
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
                onVerLista(anoSelecionado, mesSelecionado + 1, null)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Ver despesas do mês")
        }
    }
}
