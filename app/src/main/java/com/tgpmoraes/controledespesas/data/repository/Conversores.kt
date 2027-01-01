package com.tgpmoraes.controledespesas.data.repository

import com.tgpmoraes.controledespesas.data.model.AjusteMeta
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.data.model.Planejamento
import com.tgpmoraes.controledespesas.data.model.Receita
import com.tgpmoraes.controledespesas.data.model.RegistroFechamento
import com.tgpmoraes.controledespesas.data.model.RendaBase
import com.tgpmoraes.controledespesas.data.model.Ressarcimento
import com.tgpmoraes.controledespesas.data.model.TipoClassificacao

/**
 * Conversão entre documentos do Firestore (como Map) e os modelos.
 * Campos ausentes, de documentos gravados antes desta versão, recebem o
 * valor padrão; nada aqui exige que o documento tenha os campos novos.
 */
object Conversores {

    private fun numero(valor: Any?): Double? = (valor as? Number)?.toDouble()
        ?.takeIf { !it.isNaN() && !it.isInfinite() }

    private fun texto(valor: Any?): String? = (valor as? String)?.takeIf { it.isNotBlank() }

    fun classificacao(id: String, d: Map<String, Any?>): Classificacao = Classificacao(
        id = id,
        nome = d["nome"] as? String ?: "",
        metaMensal = numero(d["metaMensal"]) ?: 0.0,
        tipo = TipoClassificacao.de(d["tipo"] as? String),
        ajustesMeta = (d["ajustesMeta"] as? List<*>).orEmpty().mapNotNull { item ->
            val mapa = item as? Map<*, *> ?: return@mapNotNull null
            val aPartirDe = mapa["aPartirDe"] as? String ?: return@mapNotNull null
            val valor = numero(mapa["valor"]) ?: return@mapNotNull null
            AjusteMeta(aPartirDe, valor)
        },
        revisarEm = texto(d["revisarEm"])
    )

    /** Campos do planejamento de uma classificação, para update. */
    fun dadosPlanejamentoClassificacao(c: Classificacao): Map<String, Any?> = mapOf(
        "metaMensal" to c.metaMensal,
        "tipo" to c.tipo?.valor,
        "ajustesMeta" to c.ajustesMeta
            .sortedBy { it.aPartirDe }
            .map { mapOf("aPartirDe" to it.aPartirDe, "valor" to it.valor) },
        "revisarEm" to c.revisarEm
    )

    fun receita(id: String, d: Map<String, Any?>): Receita = Receita(
        id = id,
        descricao = d["descricao"] as? String ?: "",
        pessoa = d["pessoa"] as? String ?: "",
        valorBruto = numero(d["valorBruto"]) ?: 0.0,
        data = (d["data"] as? Number)?.toLong() ?: 0L,
        percentualTributos = numero(d["percentualTributos"]) ?: 0.0,
        valorTributos = numero(d["valorTributos"]) ?: 0.0,
        classificacaoTributosId = texto(d["classificacaoTributosId"]),
        criadaEm = (d["criadaEm"] as? Number)?.toLong() ?: 0L
    )

    fun dadosReceita(r: Receita): Map<String, Any?> = mapOf(
        "descricao" to r.descricao,
        "pessoa" to r.pessoa,
        "valorBruto" to r.valorBruto,
        "data" to r.data,
        "percentualTributos" to r.percentualTributos,
        "valorTributos" to r.valorTributos,
        "classificacaoTributosId" to r.classificacaoTributosId,
        "criadaEm" to r.criadaEm
    )

    fun ressarcimento(id: String, d: Map<String, Any?>): Ressarcimento = Ressarcimento(
        id = id,
        classificacaoId = d["classificacaoId"] as? String ?: "",
        descricao = d["descricao"] as? String ?: "",
        valor = numero(d["valor"]) ?: 0.0,
        data = (d["data"] as? Number)?.toLong() ?: 0L,
        criadoEm = (d["criadoEm"] as? Number)?.toLong() ?: 0L
    )

    fun dadosRessarcimento(r: Ressarcimento): Map<String, Any?> = mapOf(
        "classificacaoId" to r.classificacaoId,
        "descricao" to r.descricao,
        "valor" to r.valor,
        "data" to r.data,
        "criadoEm" to r.criadoEm
    )

    fun planejamento(d: Map<String, Any?>): Planejamento = Planejamento(
        rendas = (d["rendas"] as? List<*>).orEmpty().mapNotNull { item ->
            val mapa = item as? Map<*, *> ?: return@mapNotNull null
            RendaBase(
                pessoa = mapa["pessoa"] as? String ?: "",
                valorBaseBruto = numero(mapa["valorBaseBruto"]) ?: 0.0,
                percentualTributos = numero(mapa["percentualTributos"]) ?: 0.0
            )
        },
        classificacaoTributosId = texto(d["classificacaoTributosId"]),
        inicioControle = texto(d["inicioControle"]),
        reservaInicial = numero(d["reservaInicial"]) ?: 0.0
    )

    fun dadosPlanejamento(p: Planejamento): Map<String, Any?> = mapOf(
        "rendas" to p.rendas.map {
            mapOf(
                "pessoa" to it.pessoa,
                "valorBaseBruto" to it.valorBaseBruto,
                "percentualTributos" to it.percentualTributos
            )
        },
        "classificacaoTributosId" to p.classificacaoTributosId,
        "inicioControle" to p.inicioControle,
        "reservaInicial" to p.reservaInicial
    )

    /** Null se faltar algum campo obrigatório. */
    fun registro(d: Map<String, Any?>): RegistroFechamento? {
        val id = d["classificacaoId"] as? String ?: return null
        return RegistroFechamento(
            classificacaoId = id,
            ano = (d["ano"] as? Number)?.toInt() ?: return null,
            mes = (d["mes"] as? Number)?.toInt() ?: return null,
            saldoInicial = numero(d["saldoInicial"]) ?: return null,
            gasto = numero(d["gasto"]) ?: 0.0,
            metaCreditada = numero(d["metaCreditada"]) ?: 0.0,
            creditoReceitas = numero(d["creditoReceitas"]) ?: 0.0,
            saldoFinal = numero(d["saldoFinal"]) ?: 0.0
        )
    }
}
