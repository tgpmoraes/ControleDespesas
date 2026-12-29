package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.tgpmoraes.controledespesas.data.model.Receita

class ReceitaRepository {

    private val colecao = FirebaseFirestore.getInstance().collection("receitas")

    /** Receitas com data em [inicio, fim). Vazio se a leitura falhar. */
    fun buscarDoPeriodo(inicio: Long, fim: Long, onResult: (List<Receita>) -> Unit) {
        colecao
            .whereGreaterThanOrEqualTo("data", inicio)
            .whereLessThan("data", fim)
            .orderBy("data")
            .get()
            .addOnSuccessListener { snapshot ->
                onResult(snapshot.documents.map {
                    Conversores.receita(it.id, it.data.orEmpty())
                })
            }
            .addOnFailureListener {
                Log.w("Receitas", "Falha ao ler receitas", it)
                onResult(emptyList())
            }
    }

    /** Cria (id vazio) ou substitui a receita. */
    fun salvar(receita: Receita, onConcluido: (erro: Exception?) -> Unit) {
        val doc = if (receita.id.isBlank()) colecao.document() else colecao.document(receita.id)
        doc.set(Conversores.dadosReceita(receita))
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }

    fun excluir(id: String, onConcluido: (erro: Exception?) -> Unit) {
        colecao.document(id).delete()
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }
}
