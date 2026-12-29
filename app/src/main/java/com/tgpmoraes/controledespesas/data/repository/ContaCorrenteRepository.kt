package com.tgpmoraes.controledespesas.data.repository

import com.google.firebase.firestore.FirebaseFirestore

class ContaCorrenteRepository {

    private val db = FirebaseFirestore.getInstance()

    // Retorna mapa de classificacaoId -> saldo
    fun buscarSaldos(onResult: (Map<String, Double>) -> Unit) {
        db.collection("conta_corrente")
            .get()
            .addOnSuccessListener { snapshot ->
                val mapa = snapshot.documents.associate { doc ->
                    val id = doc.getString("classificacaoId") ?: doc.id
                    val saldo = doc.getDouble("saldo") ?: 0.0
                    id to saldo
                }
                onResult(mapa)
            }
    }
}