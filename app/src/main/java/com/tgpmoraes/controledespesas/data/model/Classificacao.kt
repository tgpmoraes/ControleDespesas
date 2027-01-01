package com.tgpmoraes.controledespesas.data.model

/** Como a classificação entra nos cálculos do planejamento. */
enum class TipoClassificacao(val valor: String, val rotulo: String) {
    /** Conta fixa: conta a meta inteira mesmo antes de ser paga. */
    FIXO("fixo", "Fixo"),

    /** Gasto do dia a dia: conta só o que já foi gasto. */
    VARIAVEL("variavel", "Variável"),

    /** Reserva para um pagamento futuro (ex.: tributos, IPVA). */
    PROVISAO("provisao", "Provisão"),

    /**
     * Gasto feito em nome de outra pessoa e devolvido depois (ex.: compras
     * da Luzinete). Não entra no livre nem nos próximos meses; o cartão
     * mostra quanto falta receber, e o ressarcimento lançado zera o saldo.
     */
    RESSARCIVEL("ressarcivel", "Ressarcível");

    companion object {
        /** Lê o campo "tipo" do Firestore; ausente ou inválido = null. */
        fun de(texto: String?): TipoClassificacao? = entries.find { it.valor == texto }
    }
}

/** Mudança programada da meta, a partir do mês "AAAA-MM" (inclusive). */
data class AjusteMeta(
    val aPartirDe: String = "",
    val valor: Double = 0.0
)

data class Classificacao(
    val id: String = "",
    val nome: String = "",
    val metaMensal: Double = 0.0,
    /** Null = "a definir": calculada como variável, sem alterar o banco. */
    val tipo: TipoClassificacao? = null,
    val ajustesMeta: List<AjusteMeta> = emptyList(),
    /** Mês "AAAA-MM" em que a meta deve ser revista, ou null. */
    val revisarEm: String? = null
) {
    val tipoEfetivo: TipoClassificacao
        get() = tipo ?: TipoClassificacao.VARIAVEL
}
