package com.tgpmoraes.controledespesas.domain.planejamento

import com.tgpmoraes.controledespesas.data.model.AjusteMeta
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.domain.util.MesRef

/**
 * Meta que vale em um mês: o valor do ajuste com o maior aPartirDe menor
 * ou igual ao mês; sem ajuste aplicável, a metaMensal. Ajustes com mês
 * inválido ou valor negativo são ignorados. É a mesma regra de
 * metaVigente em functions/src/fechamento.ts.
 */
object MetaVigente {

    fun calcular(metaMensal: Double, ajustes: List<AjusteMeta>, mes: MesRef): Double {
        var escolhido: Pair<MesRef, Double>? = null
        for (ajuste in ajustes) {
            val inicio = MesRef.ler(ajuste.aPartirDe) ?: continue
            if (ajuste.valor < 0 || ajuste.valor.isNaN() || inicio > mes) continue
            if (escolhido == null || inicio >= escolhido.first) {
                escolhido = inicio to ajuste.valor
            }
        }
        return escolhido?.second ?: metaMensal
    }
}

fun Classificacao.metaVigente(mes: MesRef): Double =
    MetaVigente.calcular(metaMensal, ajustesMeta, mes)
