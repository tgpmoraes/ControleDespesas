package com.tgpmoraes.controledespesas.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Lista de opções fixa, com rótulo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SeletorOpcoes(
    rotulo: String,
    opcoes: List<T>,
    selecionada: T?,
    texto: (T) -> String,
    onSelecionar: (T) -> Unit,
    modifier: Modifier = Modifier,
    textoVazio: String = ""
) {
    var aberto by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = aberto,
        onExpandedChange = { aberto = !aberto },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selecionada?.let(texto) ?: textoVazio,
            onValueChange = {},
            readOnly = true,
            label = { Text(rotulo) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(aberto) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = aberto, onDismissRequest = { aberto = false }) {
            opcoes.forEach { opcao ->
                DropdownMenuItem(
                    text = { Text(texto(opcao)) },
                    onClick = {
                        onSelecionar(opcao)
                        aberto = false
                    }
                )
            }
        }
    }
}

/** Texto de erro ou aviso, com a cor de erro. */
@Composable
fun TextoErro(texto: String, modifier: Modifier = Modifier) {
    Text(
        text = texto,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier
    )
}
