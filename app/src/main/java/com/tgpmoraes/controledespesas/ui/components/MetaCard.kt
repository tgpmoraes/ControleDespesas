package com.tgpmoraes.controledespesas.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import com.tgpmoraes.controledespesas.domain.util.ValorUtils.formatarMoeda
import kotlin.math.abs

@Composable
fun MetaCard(
    meta: MetaResumo,
    onClick: (String) -> Unit
) {
    // A cor depende só de estar estourado (restante < 0), não do
    // percentual: com disponível zero ou negativo não há percentual.
    val corDestaque = if (meta.estourado) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .clickable {
                onClick(meta.classificacaoNome)
            },
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {

            Text(
                text = meta.classificacaoNome,
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { meta.progresso },
                color = corDestaque,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            val percentual = meta.percentual
            val textoValores = buildString {
                append(formatarMoeda(meta.totalGasto))
                append(" / ")
                append(formatarMoeda(meta.saldoDisponivel))
                if (percentual != null) {
                    append(" (%.0f%%)".format(percentual * 100))
                }
            }

            Text(
                text = textoValores,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = if (meta.estourado)
                    "Estourado em ${formatarMoeda(abs(meta.restante))}"
                else
                    "Resta ${formatarMoeda(meta.restante)}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (meta.estourado)
                    MaterialTheme.colorScheme.error
                else
                    MaterialTheme.colorScheme.onSurface
            )

            meta.avisoSaldo?.let { aviso ->
                Text(
                    text = "Disponível $aviso",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
