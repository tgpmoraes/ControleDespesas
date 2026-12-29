package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.tgpmoraes.controledespesas.data.model.Classificacao

class ClassificacaoRepository {

    private val colecao = FirebaseFirestore.getInstance().collection("classificacoes")

    /** Escuta as classificações; cada mudança chama [onResult] de novo. */
    fun escutar(onResult: (List<Classificacao>) -> Unit): ListenerRegistration =
        colecao.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("Firestore", "Erro ao ler classificações", error)
                return@addSnapshotListener
            }
            onResult(snapshot?.documents.orEmpty().map {
                Conversores.classificacao(it.id, it.data.orEmpty())
            })
        }

    /** Grava tipo, meta, ajustes e mês de revisão (não mexe no nome). */
    fun salvarPlanejamento(
        classificacao: Classificacao,
        onConcluido: (erro: Exception?) -> Unit
    ) {
        colecao.document(classificacao.id)
            .update(Conversores.dadosPlanejamentoClassificacao(classificacao))
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }
}
