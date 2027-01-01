package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.tgpmoraes.controledespesas.data.model.Ressarcimento

class RessarcimentoRepository {

    private val colecao = FirebaseFirestore.getInstance().collection("ressarcimentos")

    /** Ressarcimentos com data em [inicio, fim). Vazio se a leitura falhar. */
    fun buscarDoPeriodo(inicio: Long, fim: Long, onResult: (List<Ressarcimento>) -> Unit) {
        colecao
            .whereGreaterThanOrEqualTo("data", inicio)
            .whereLessThan("data", fim)
            .orderBy("data")
            .get()
            .addOnSuccessListener { snapshot ->
                onResult(snapshot.documents.map {
                    Conversores.ressarcimento(it.id, it.data.orEmpty())
                })
            }
            .addOnFailureListener {
                Log.w("Ressarcimentos", "Falha ao ler ressarcimentos", it)
                onResult(emptyList())
            }
    }

    /** Cria um ressarcimento (o id é gerado pelo Firestore). */
    fun criar(ressarcimento: Ressarcimento, onConcluido: (erro: Exception?) -> Unit) {
        colecao.document().set(Conversores.dadosRessarcimento(ressarcimento))
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }

    fun excluir(id: String, onConcluido: (erro: Exception?) -> Unit) {
        colecao.document(id).delete()
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }
}
