package com.tgpmoraes.controledespesas.domain.planejamento

import com.tgpmoraes.controledespesas.data.model.AjusteMeta
import com.tgpmoraes.controledespesas.data.model.Classificacao
import com.tgpmoraes.controledespesas.domain.util.MesRef
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mesmos casos de "meta vigente" em functions/test/fechamento.test.ts. */
class MetaVigenteTest {

    private val ajustes = listOf(
        AjusteMeta("2027-03", 700.0),
        AjusteMeta("2027-01", 600.0),
        AjusteMeta("inválido", 1.0),
        AjusteMeta("2026-12", -5.0)
    )

    private fun meta(ajustes: List<AjusteMeta>, ano: Int, mes: Int) =
        MetaVigente.calcular(500.0, ajustes, MesRef(ano, mes))

    @Test
    fun semAjustesValeAMetaMensal() {
        assertEquals(500.0, meta(emptyList(), 2026, 12), 0.0)
    }

    @Test
    fun usaOAjusteComOMaiorAPartirDeAteOMes() {
        assertEquals(500.0, meta(ajustes, 2026, 12), 0.0)
        assertEquals(600.0, meta(ajustes, 2027, 1), 0.0)
        assertEquals(600.0, meta(ajustes, 2027, 2), 0.0)
        assertEquals(700.0, meta(ajustes, 2027, 3), 0.0)
        assertEquals(700.0, meta(ajustes, 2028, 1), 0.0)
    }

    @Test
    fun viradaDoAnoUsaOAjusteDeJaneiro() {
        val c = Classificacao(
            id = "a", metaMensal = 500.0,
            ajustesMeta = listOf(AjusteMeta("2027-01", 650.0))
        )
        assertEquals(500.0, c.metaVigente(MesRef(2026, 12)), 0.0)
        assertEquals(650.0, c.metaVigente(MesRef(2026, 12).seguinte()), 0.0)
    }

    @Test
    fun mesRefNaViradaDoAno() {
        assertEquals(MesRef(2027, 1), MesRef(2026, 12).seguinte())
        assertEquals(MesRef(2026, 12), MesRef(2027, 1).anterior())
        assertEquals(MesRef(2025, 11), MesRef(2026, 1).mais(-2))
        assertEquals("2027-01", MesRef(2027, 1).formatar())
        assertEquals(MesRef(2027, 1), MesRef.ler("2027-01"))
        assertEquals(null, MesRef.ler("2027-13"))
    }
}
