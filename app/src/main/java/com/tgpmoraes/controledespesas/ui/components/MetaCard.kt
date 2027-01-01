package com.tgpmoraes.controledespesas.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tgpmoraes.controledespesas.data.model.MetaResumo
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao
import com.tgpmoraes.controledespesas.domain.util.DateUtils
import com.tgpmoraes.controledespesas.domain.util.ValorUtils.formatarMoeda
import com.tgpmoraes.controledespesas.ui.viewmodel.DetalheMeta
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val formatoData = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Composable
fun MetaCard(
    meta: MetaResumo,
    detalhe: DetalheMeta? = null,
    onRessarcir: (MetaResumo) -> Unit = {},
    onClick: (MetaResumo) -> Unit
) {
    val provisao = meta.classificacaoId != null && meta.tipo == TipoClassificacao.PROVISAO
    val ressarcivel = meta.classificacaoId != null && meta.tipo == TipoClassificacao.RESSARCIVEL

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
            .clickable { onClick(meta) },
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {

            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    text = meta.classificacaoNome,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (detalhe?.reverMeta == true) {
                    Text(
                        "Rever meta",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            if (ressarcivel) {
                // Ressarcível: o que importa é quanto falta receber.
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        meta.aReceber > 0 -> "A receber ${formatarMoeda(meta.aReceber)}"
                        meta.restante > 0 -> "Recebido a mais ${formatarMoeda(meta.restante)}"
                        else -> "Quitado"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = if (meta.aReceber > 0) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurface
                )
                val ressarcidoNoMes = detalhe?.ressarcimentos.orEmpty().sumOf { it.valor }
                Text(
                    text = "Gasto no mês ${formatarMoeda(meta.totalGasto)}" +
                        (if (ressarcidoNoMes > 0) " · ressarcido ${formatarMoeda(ressarcidoNoMes)}" else ""),
                    style = MaterialTheme.typography.bodySmall
                )
                if (detalhe?.podeRessarcir == true) {
                    TextButton(
                        onClick = { onRessarcir(meta) },
                        contentPadding = PaddingValues(horizontal = 0.dp)
                    ) {
                        Text(if (ressarcidoNoMes > 0) "Ressarcimentos" else "Registrar ressarcimento")
                    }
                }
            } else if (provisao) {
                // Provisão: o que importa é o saldo guardado, não o percentual gasto.
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Reservado ${formatarMoeda(meta.reservado)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (meta.reservado < 0) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Pago no mês ${formatarMoeda(meta.totalGasto)} · meta ${formatarMoeda(meta.metaMensal)}",
                    style = MaterialTheme.typography.bodySmall
                )
                detalhe?.proximoPagamento?.let { d ->
                    Text(
                        text = "Próximo pagamento: ${formatarMoeda(d.valor)} em " +
                            DateUtils.dataLocal(d.data).format(formatoData) +
                            (d.descricao.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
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

                detalhe?.ritmo?.let { r ->
                    val d = r.diferenca
                    Text(
                        text = "No ano: " + when {
                            d > 0 -> "${formatarMoeda(d)} abaixo do previsto"
                            d < 0 -> "${formatarMoeda(-d)} acima do previsto"
                            else -> "dentro do previsto"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (d < 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (meta.classificacaoId != null && !meta.tipoDefinido) {
                Text(
                    text = "Tipo a definir",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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
