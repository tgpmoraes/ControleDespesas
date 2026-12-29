package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.tgpmoraes.controledespesas.data.model.RegistroFechamento

/**
 * Saldos por classificação.
 *
 * Convenção: conta_corrente.saldo é o valor disponível para o mês em
 * aberto, já com a meta desse mês incluída (o crédito das receitas do mês
 * em aberto ainda não está nele). A coleção "fechamentos" (gravada só
 * pelas Cloud Functions) guarda, por classificação e mês, o saldoInicial,
 * o creditoReceitas e o saldoFinal.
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
     * Registros de "fechamentos" do mês, por classificacaoId.
     * Se a leitura falhar (ex.: regra ainda não publicada), devolve vazio,
     * o que o painel trata como "sem histórico".
     */
    fun buscarRegistrosDoMes(
        ano: Int,
        mes: Int,
        onResult: (Map<String, RegistroFechamento>) -> Unit
    ) {
        db.collection("fechamentos")
            .whereEqualTo("ano", ano)
            .whereEqualTo("mes", mes)
            .get()
            .addOnSuccessListener { snapshot ->
                onResult(
                    snapshot.documents
                        .mapNotNull { Conversores.registro(it.data.orEmpty()) }
                        .associateBy { it.classificacaoId }
                )
            }
            .addOnFailureListener {
                Log.w("ContaCorrente", "Falha ao ler fechamentos de $mes/$ano", it)
                onResult(emptyMap())
            }
    }

    /** Todos os registros a partir de [anoInicial] (inclusive). */
    fun buscarRegistrosDesde(
        anoInicial: Int,
        onResult: (List<RegistroFechamento>) -> Unit
    ) {
        db.collection("fechamentos")
            .whereGreaterThanOrEqualTo("ano", anoInicial)
            .get()
            .addOnSuccessListener { snapshot ->
                onResult(snapshot.documents.mapNotNull { Conversores.registro(it.data.orEmpty()) })
            }
            .addOnFailureListener {
                Log.w("ContaCorrente", "Falha ao ler fechamentos desde $anoInicial", it)
                onResult(emptyList())
            }
    }
}
