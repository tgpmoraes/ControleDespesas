package com.tgpmoraes.controledespesas.data.repository

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.tgpmoraes.controledespesas.domain.ciclos.HistoricoCiclos
import com.tgpmoraes.controledespesas.domain.ciclos.MudancaCiclo
import com.tgpmoraes.controledespesas.domain.util.MesRef

/**
 * Histórico do dia de início de ciclo de cada fonte (cartão), por mês.
 *
 * Coleção "ciclosFonte" no Firestore, um documento por fonte+ano+mês, com
 * id previsível "{fonteId}_{ano}_{mes com 2 dígitos}" (evita duplicidade).
 * Regras do cálculo em CiclosCartao.
 *
 * Consultar não grava: as telas leem o histórico inteiro e calculam o dia
 * de cada mês em memória. Só a tela Cartões ([aplicarMudanca]) e o
 * fechamento mensal (Cloud Functions) gravam documentos.
 */
class CicloFonteRepository {

    private val db = FirebaseFirestore.getInstance()
    private val colecao = db.collection("ciclosFonte")

    /**
     * Lê todos os documentos de ciclosFonte. Se a leitura falhar, devolve
     * um histórico vazio (cada cartão usa o dia da própria fonte).
     */
    fun carregarHistorico(callback: (HistoricoCiclos) -> Unit) {
        colecao.get()
            .addOnSuccessListener { snapshot ->
                callback(
                    montarHistorico(snapshot.documents.map { it.id to it.data.orEmpty() })
                )
            }
            .addOnFailureListener {
                Log.w("CicloFonte", "Falha ao ler ciclosFonte; usando o dia das fontes", it)
                callback(HistoricoCiclos())
            }
    }

    /**
     * Grava a mudança em um único lote: os documentos de ciclosFonte e,
     * se for o caso, o novo fontes.diaInicioCiclo.
     */
    fun aplicarMudanca(
        fonteId: String,
        mudanca: MudancaCiclo,
        onConcluido: (erro: Exception?) -> Unit
    ) {
        val lote = db.batch()
        for ((mes, dia) in mudanca.ciclos) {
            lote.set(
                colecao.document(docId(fonteId, mes)),
                mapOf(
                    "fonteId" to fonteId,
                    "ano" to mes.ano,
                    "mes" to mes.mes,
                    "diaInicioCiclo" to dia
                )
            )
        }
        mudanca.novoDiaFonte?.let {
            lote.update(db.collection("fontes").document(fonteId), "diaInicioCiclo", it)
        }
        lote.commit()
            .addOnSuccessListener { onConcluido(null) }
            .addOnFailureListener { onConcluido(it) }
    }

    companion object {
        fun docId(fonteId: String, mes: MesRef): String =
            "${fonteId}_${mes.ano}_${mes.mes.toString().padStart(2, '0')}"

        private val padraoId = Regex("""^(.+)_(\d{4})_(\d{2})$""")

        /**
         * Monta o histórico a partir de (id, dados). Usa os campos do
         * documento e, se faltarem, o formato do id.
         */
        fun montarHistorico(documentos: List<Pair<String, Map<String, Any?>>>): HistoricoCiclos {
            val porFonte = mutableMapOf<String, MutableMap<MesRef, Int>>()
            for ((id, d) in documentos) {
                val partes = padraoId.matchEntire(id)?.groupValues
                val fonteId = d["fonteId"] as? String ?: partes?.get(1) ?: continue
                val ano = (d["ano"] as? Number)?.toInt() ?: partes?.get(2)?.toInt() ?: continue
                val mes = (d["mes"] as? Number)?.toInt() ?: partes?.get(3)?.toInt() ?: continue
                val dia = (d["diaInicioCiclo"] as? Number)?.toInt() ?: continue
                if (mes !in 1..12 || dia !in 1..31) continue
                porFonte.getOrPut(fonteId) { mutableMapOf() }[MesRef(ano, mes)] = dia
            }
            return HistoricoCiclos(porFonte)
        }
    }
}
