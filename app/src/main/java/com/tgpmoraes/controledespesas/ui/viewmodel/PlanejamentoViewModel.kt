package com.tgpmoraes.controledespesas.ui.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.google.firebase.firestore.ListenerRegistration
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.repository.ClassificacaoRepository
import com.tgpmoraes.controledespesas.data.repository.PlanejamentoRepository

class PlanejamentoViewModel : ViewModel() {

    private val planejamentoRepository = PlanejamentoRepository()
    private val classificacaoRepository = ClassificacaoRepository()

    /** Null enquanto o documento não existir. */
    private val _planejamento = mutableStateOf<Planejamento?>(null)
    val planejamento: State<Planejamento?> = _planejamento

    /** False até a primeira resposta (para não abrir o formulário vazio). */
    private val _carregado = mutableStateOf(false)
    val carregado: State<Boolean> = _carregado

    private val _classificacoes = mutableStateOf<List<Classificacao>>(emptyList())
    val classificacoes: State<List<Classificacao>> = _classificacoes

    private val _mensagem = mutableStateOf<String?>(null)
    val mensagem: State<String?> = _mensagem

    private val ouvintes = mutableListOf<ListenerRegistration>()

    init {
        ouvintes += planejamentoRepository.escutar {
            _planejamento.value = it
            _carregado.value = true
        }
        ouvintes += classificacaoRepository.escutar { lista ->
            _classificacoes.value = lista.sortedBy { it.nome.lowercase() }
        }
    }

    override fun onCleared() {
        ouvintes.forEach { it.remove() }
    }

    fun salvarPlanejamento(planejamento: Planejamento) {
        planejamentoRepository.salvar(planejamento) { erro ->
            _mensagem.value = erro?.let { "Não foi possível salvar: ${it.message}" } ?: "Planejamento salvo."
        }
    }

    fun salvarClassificacao(classificacao: Classificacao) {
        classificacaoRepository.salvarPlanejamento(classificacao) { erro ->
            _mensagem.value = erro?.let { "Não foi possível salvar: ${it.message}" }
                ?: "Classificação ${classificacao.nome} salva."
        }
    }
}
