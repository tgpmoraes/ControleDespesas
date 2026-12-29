package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.tgpmoraes.controledespesas.domain.util.MesRef

/** Chamadas ao fechamento mensal nas Cloud Functions. */
class FechamentoRepository {

    private val functions = FirebaseFunctions.getInstance("us-central1")

    /**
     * Chama reprocessarFechamentoMensal para cada mês, em ordem, parando no
     * primeiro erro. Reprocessar é idempotente: tentar de novo é seguro.
     *
     * @param onConcluido recebe os meses reprocessados e, se houver, a
     *   mensagem de erro do mês que falhou.
     */
    fun reprocessarEmSequencia(
        meses: List<MesRef>,
        onConcluido: (feitos: List<MesRef>, erro: String?) -> Unit
    ) {
        fun proximo(indice: Int, feitos: List<MesRef>) {
            if (indice == meses.size) {
                onConcluido(feitos, null)
                return
            }
            val mes = meses[indice]
            functions.getHttpsCallable("reprocessarFechamentoMensal")
                .call(mapOf("ano" to mes.ano, "mes" to mes.mes))
                .addOnSuccessListener { proximo(indice + 1, feitos + mes) }
                .addOnFailureListener { erro ->
                    Log.w("Fechamento", "Falha ao reprocessar ${mes.rotulo()}", erro)
                    val detalhe = (erro as? FirebaseFunctionsException)?.message ?: erro.message
                    onConcluido(feitos, "${mes.rotulo()}: ${detalhe ?: "erro desconhecido"}")
                }
        }
        proximo(0, emptyList())
    }
}
