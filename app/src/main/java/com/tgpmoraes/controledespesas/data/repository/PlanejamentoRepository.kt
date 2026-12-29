package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.tgpmoraes.controledespesas.data.model.Planejamento

/** Documento configuracoes/planejamento. */
class PlanejamentoRepository {

    private val documento = FirebaseFirestore.getInstance()
        .collection("configuracoes")
        .document("planejamento")

    /**
     * Escuta o planejamento. Chama [onResult] com null enquanto o
     * documento não existir (ou se a leitura falhar).
     */
    fun escutar(onResult: (Planejamento?) -> Unit): ListenerRegistration =
        documento.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w("Planejamento", "Falha ao ler o planejamento", error)
                onResult(null)
                return@addSnapshotListener
            }
            onResult(
                snapshot?.takeIf { it.exists() }
                    ?.let { Conversores.planejamento(it.data.orEmpty()) }
            )
        }

    fun salvar(planejamento: Planejamento, onConcluido: (erro: Exception?) -> Unit) {
        documento.set(Conversores.dadosPlanejamento(planejamento))
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }
}
