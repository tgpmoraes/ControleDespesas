package com.tgpmoraes.controledespesas.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.tgpmoraes.controledespesas.data.model.CicloFonte
import com.tgpmoraes.controledespesas.data.model.Fonte
import com.tgpmoraes.controledespesas.domain.util.DateUtils

/**
 * Resultado de um período de ciclo de cartão, já com os dois dias que o
 * originaram (o do mês atual, que fecha o ciclo, e o do mês anterior, que
 * abre) — úteis para exibir a descrição do ciclo na tela.
 */
data class PeriodoCiclo(
    val inicio: Long,
    val fim: Long,
    val diaFimCiclo: Int,
    val diaInicioCicloAnterior: Int
)

/**
 * Histórico do dia de início de ciclo de cada fonte (cartão), por mês.
 *
 * Coleção "ciclosFonte" no Firestore, um documento por fonte+ano+mês, com
 * id previsível "{fonteId}_{ano}_{mes com 2 dígitos}" (evita duplicidade).
 *
 * Fluxo pensado para uso sem tela: quando o mês vira, [garantirCiclo] cria
 * automaticamente a linha do novo mês repetindo o dia do mês anterior; ao
 * saber o novo dia informado pela operadora do cartão, basta editar esse
 * documento direto no Firestore.
 */
class CicloFonteRepository {

    private val db = FirebaseFirestore.getInstance()
    private val colecao = db.collection("ciclosFonte")

    private fun docId(fonteId: String, ano: Int, mes: Int): String {
        val mesFormatado = mes.toString().padStart(2, '0')
        return "${fonteId}_${ano}_$mesFormatado"
    }

    fun buscarCiclo(
        fonteId: String,
        ano: Int,
        mes: Int,
        callback: (CicloFonte?) -> Unit
    ) {
        colecao.document(docId(fonteId, ano, mes))
            .get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    callback(
                        CicloFonte(
                            id = doc.id,
                            fonteId = doc.getString("fonteId") ?: fonteId,
                            ano = (doc.getLong("ano") ?: ano.toLong()).toInt(),
                            mes = (doc.getLong("mes") ?: mes.toLong()).toInt(),
                            diaInicioCiclo = (doc.getLong("diaInicioCiclo") ?: 1L).toInt()
                        )
                    )
                } else {
                    callback(null)
                }
            }
            .addOnFailureListener { callback(null) }
    }

    private fun salvarCiclo(
        fonteId: String,
        ano: Int,
        mes: Int,
        diaInicioCiclo: Int,
        callback: (CicloFonte) -> Unit
    ) {
        val dados = mapOf(
            "fonteId" to fonteId,
            "ano" to ano,
            "mes" to mes,
            "diaInicioCiclo" to diaInicioCiclo
        )

        val resultado = CicloFonte(
            id = docId(fonteId, ano, mes),
            fonteId = fonteId,
            ano = ano,
            mes = mes,
            diaInicioCiclo = diaInicioCiclo
        )

        colecao.document(docId(fonteId, ano, mes))
            .set(dados)
            .addOnSuccessListener { callback(resultado) }
            .addOnFailureListener { callback(resultado) }
    }

    /**
     * Garante que exista uma linha de ciclo para fonteId/ano/mes.
     * Se não existir:
     *  - repete o diaInicioCiclo do mês anterior, se já houver histórico;
     *  - senão (primeira vez / migração), usa o fonte.diaInicioCiclo atual
     *    como valor inicial daquele mês.
     */
    fun garantirCiclo(
        fonte: Fonte,
        ano: Int,
        mes: Int,
        callback: (CicloFonte) -> Unit
    ) {
        val diaFallback = fonte.diaInicioCiclo ?: return

        buscarCiclo(fonte.id, ano, mes) { existente ->
            if (existente != null) {
                callback(existente)
                return@buscarCiclo
            }

            val anoAnterior = if (mes == 1) ano - 1 else ano
            val mesAnterior = if (mes == 1) 12 else mes - 1

            buscarCiclo(fonte.id, anoAnterior, mesAnterior) { anterior ->
                salvarCiclo(fonte.id, ano, mes, anterior?.diaInicioCiclo ?: diaFallback, callback)
            }
        }
    }

    /**
     * Calcula o período (início, fim) do ciclo de fatura de uma fonte de
     * cartão para ano/mes: o dia registrado no PRÓPRIO mês fecha o ciclo, e
     * o dia registrado no mês ANTERIOR abre — assim, se o dia mudar de um
     * mês para o outro, os meses passados continuam usando o dia vigente
     * na época.
     */
    fun buscarPeriodoCiclo(
        fonte: Fonte,
        ano: Int,
        mes: Int,
        callback: (PeriodoCiclo) -> Unit
    ) {
        if (fonte.diaInicioCiclo == null) return

        val anoAnterior = if (mes == 1) ano - 1 else ano
        val mesAnterior = if (mes == 1) 12 else mes - 1

        garantirCiclo(fonte, ano, mes) { cicloAtual ->
            garantirCiclo(fonte, anoAnterior, mesAnterior) { cicloAnterior ->
                val (inicio, fim) = DateUtils.calcularPeriodoCiclo(
                    diaFimCiclo = cicloAtual.diaInicioCiclo,
                    diaInicioCicloAnterior = cicloAnterior.diaInicioCiclo,
                    ano = ano,
                    mes = mes
                )
                callback(
                    PeriodoCiclo(
                        inicio = inicio,
                        fim = fim,
                        diaFimCiclo = cicloAtual.diaInicioCiclo,
                        diaInicioCicloAnterior = cicloAnterior.diaInicioCiclo
                    )
                )
            }
        }
    }
}
