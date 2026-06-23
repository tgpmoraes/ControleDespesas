package com.tgpmoraes.controledespesas.ui.screen

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tgpmoraes.controledespesas.ui.viewmodel.ListaDespesasFonteViewModel
import java.util.Date

@Composable
fun ListaDespesasFonteScreen(
    ano: Int,
    mes: Int,
    fonteId: String?,
    onVoltar: () -> Unit,
    viewModel: ListaDespesasFonteViewModel = viewModel()
) {

    val despesas by viewModel.despesas.collectAsState()

    LaunchedEffect(Unit) {
        Log.d("DEBUG_LISTA_FONTE", "Ano: $ano")
        Log.d("DEBUG_LISTA_FONTE", "Mes: $mes")
        Log.d("DEBUG_LISTA_FONTE", "FonteId: $fonteId")
        viewModel.carregarDespesas(
            ano,
            mes,
            fonteId
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {

        Button(onClick = onVoltar) {
            Text("Voltar")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Despesas da fonte",
            style = MaterialTheme.typography.titleLarge
        )

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn {
            items(despesas) { despesa ->

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {

                        Text(
                            text = despesa.descricao,
                            style = MaterialTheme.typography.bodyLarge
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "R$ %.2f".format(despesa.valor),
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            text = Date(despesa.data).toString(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
