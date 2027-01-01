package com.tgpmoraes.controledespesas.ui

import androidx.compose.runtime.*
import com.tgpmoraes.controledespesas.data.model.Despesa
import com.tgpmoraes.controledespesas.data.repository.FonteRepository
import com.tgpmoraes.controledespesas.domain.metas.FiltroClassificacao
import com.tgpmoraes.controledespesas.ui.screen.CadastroDespesaScreen
import com.tgpmoraes.controledespesas.ui.screen.CartoesScreen
import com.tgpmoraes.controledespesas.ui.screen.PlanejamentoScreen
import com.tgpmoraes.controledespesas.ui.screen.ReceitasScreen
import com.tgpmoraes.controledespesas.ui.screen.ConsolidadoFontesScreen
import com.tgpmoraes.controledespesas.ui.screen.DashboardMetasScreen
import com.tgpmoraes.controledespesas.ui.screen.ListaDespesasFonteScreen
import com.tgpmoraes.controledespesas.ui.screen.ListaDespesasScreen
import java.util.Calendar

@Composable
fun AppContent() {
    var telaAtual by remember { mutableStateOf("dashboard") }
    var despesaSelecionada by remember { mutableStateOf<Despesa?>(null) }
    var filtroSelecionado by remember { mutableStateOf<FiltroClassificacao>(FiltroClassificacao.Todas) }


    // 🗓️ estado global do período selecionado (mês de 1 a 12 em toda a navegação)
    var mesSelecionado by remember { mutableStateOf(Calendar.getInstance().get(Calendar.MONTH) + 1) }
    var anoSelecionado by remember { mutableStateOf(Calendar.getInstance().get(Calendar.YEAR)) }

    var fonteSelecionadaId by remember { mutableStateOf<String?>(null) }
    var diaInicioCicloSelecionado by remember { mutableStateOf<Int?>(null) }

    // Tela para onde o cadastro volta (a que abriu a edição).
    var origemCadastro by remember { mutableStateOf("dashboard") }

    when (telaAtual) {
        "dashboard" -> DashboardMetasScreen(
            onNovaDespesa = {
                origemCadastro = "dashboard"
                telaAtual = "cadastro"
            },
            onVerLista = { ano, mes, filtro ->
                anoSelecionado = ano
                mesSelecionado = mes
                filtroSelecionado = filtro
                telaAtual = "lista"
            },
            onVerConsolidado = { ano, mes ->
                anoSelecionado = ano
                mesSelecionado = mes
                telaAtual = "consolidado"
            },
            onVerReceitas = { ano, mes ->
                anoSelecionado = ano
                mesSelecionado = mes
                telaAtual = "receitas"
            },
            onVerPlanejamento = { telaAtual = "planejamento" },
            onVerCartoes = { telaAtual = "cartoes" }
        )

        "receitas" -> ReceitasScreen(
            ano = anoSelecionado,
            mes = mesSelecionado,
            onVoltar = { telaAtual = "dashboard" }
        )

        "planejamento" -> PlanejamentoScreen(onVoltar = { telaAtual = "dashboard" })

        "cartoes" -> CartoesScreen(onVoltar = { telaAtual = "dashboard" })

        "cadastro" -> CadastroDespesaScreen(
            despesaParaEdicao = despesaSelecionada,
            onVoltar = {
                despesaSelecionada = null
                telaAtual = origemCadastro
            }
        )
        "lista" -> ListaDespesasScreen(
            ano = anoSelecionado,
            mes = mesSelecionado,
            filtro = filtroSelecionado,
            onEditar = { despesa ->
                despesaSelecionada = despesa
                origemCadastro = "lista"
                telaAtual = "cadastro"
            },
            onVoltar = {
                filtroSelecionado = FiltroClassificacao.Todas
                telaAtual = "dashboard"
            }
        )
        "consolidado" -> ConsolidadoFontesScreen(
            ano = anoSelecionado,
            mes = mesSelecionado,
            onVoltar = { telaAtual = "dashboard" },
            onVerDespesasFonte = { ano, mes, fonteId ->

                anoSelecionado = ano
                mesSelecionado = mes
                fonteSelecionadaId = fonteId

                telaAtual = "listaFonte"
            }
        )

        "listaFonte" -> ListaDespesasFonteScreen(
            ano = anoSelecionado,
            mes = mesSelecionado,
            fonteId = fonteSelecionadaId,
            onEditar = { despesa ->
                despesaSelecionada = despesa
                origemCadastro = "listaFonte"
                telaAtual = "cadastro"
            },
            onVoltar = {
                telaAtual = "consolidado"
            }
        )

    }
}