package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Saldos por classificação.
 *
 * Convenção: conta_corrente.saldo é o valor disponível para o mês em
 * aberto, já com a meta desse mês incluída. A coleção "fechamentos"
 * (gravada só pelas Cloud Functions) guarda, por classificação e mês, o
 * saldoInicial — o disponível que aquele mês teve — e o saldoFinal.
 */
class ContaCorrenteRepository {

    private val db = FirebaseFirestore.getInstance()

    // Retorna mapa de classificacaoId -> saldo (vazio se a leitura falhar)
    fun buscarSaldos(onResult: (Map<String, Double>) -> Unit) {
        db.collection("conta_corrente")
            .get()
            .addOnSuccessListener { snapshot ->
                val mapa = snapshot.documents.mapNotNull { doc ->
                    val id = doc.getString("classificacaoId") ?: doc.id
                    val saldo = doc.getDouble("saldo") ?: return@mapNotNull null
                    id to saldo
                }.toMap()
                onResult(mapa)
            }
            .addOnFailureListener {
                Log.e("ContaCorrente", "Falha ao ler conta_corrente", it)
                onResult(emptyMap())
            }
    }

    /**
     * Mapa classificacaoId -> saldoInicial do mês em "fechamentos".
     * Se a leitura falhar (ex.: regra ainda não publicada), devolve vazio,
     * o que o painel trata como "sem histórico".
     */
    fun buscarSaldosIniciais(
        ano: Int,
        mes: Int,
        onResult: (Map<String, Double>) -> Unit
    ) {
        db.collection("fechamentos")
            .whereEqualTo("ano", ano)
            .whereEqualTo("mes", mes)
            .get()
            .addOnSuccessListener { snapshot ->
                val mapa = snapshot.documents.mapNotNull { doc ->
                    val id = doc.getString("classificacaoId") ?: return@mapNotNull null
                    val saldo = doc.getDouble("saldoInicial") ?: return@mapNotNull null
                    id to saldo
                }.toMap()
                onResult(mapa)
            }
            .addOnFailureListener {
                Log.w("ContaCorrente", "Falha ao ler fechamentos de $mes/$ano", it)
                onResult(emptyMap())
            }
    }
}
