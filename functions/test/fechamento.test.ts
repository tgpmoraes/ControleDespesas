import {describe, test} from "node:test";
import assert from "node:assert/strict";
import {
  ClassificacaoFechamento,
  ContaCorrente,
  ErroFechamento,
  PlanoFechamento,
  RegistroFechamento,
  ResumoGastos,
  calcularPeriodo,
  calcularPeriodoCiclo,
  diaCicloVigente,
  filtrarDespesasDoPeriodo,
  idFechamento,
  lerRegistroFechamento,
  mesAnterior,
  mesNoFuso,
  metaVigente,
  planejarFechamento,
  somarCreditos,
  somarCreditosReceitas,
  somarGastos,
  somarRessarcimentos,
} from "../src/fechamento";

// ---------------------------------------------------------------------
// Banco em memória: simula as leituras e gravações feitas em index.ts.
// ---------------------------------------------------------------------

interface Estado {
  classificacoes: ClassificacaoFechamento[];
  contas: Map<string, ContaCorrente & {classificacaoId?: string}>;
  fechamentos: Map<string, RegistroFechamento>;
}

/**
 * @param {Record<string, number>} metas - metaMensal por classificação
 * @param {Record<string, number>} saldos - conta_corrente.saldo
 * @return {Estado} Estado inicial
 */
function estadoInicial(
  metas: Record<string, unknown>,
  saldos: Record<string, number>
): Estado {
  return {
    classificacoes: Object.entries(metas).map(([id, metaMensal]) => ({
      id, metaMensal,
    })),
    contas: new Map(
      Object.entries(saldos).map(([id, saldo]) => [id, {saldo}])
    ),
    fechamentos: new Map(),
  };
}

/**
 * Instante no horário de Brasília (UTC-3).
 * @param {number} ano - Ano
 * @param {number} mes - Mês (1..12)
 * @param {number} dia - Dia
 * @param {number} hora - Hora local
 * @param {number} minuto - Minuto
 * @return {number} Instante em ms
 */
function emBrasilia(
  ano: number, mes: number, dia: number, hora = 12, minuto = 0
): number {
  return Date.UTC(ano, mes - 1, dia, hora + 3, minuto);
}

/**
 * @param {Record<string, number>} porId - Gasto por classificação
 * @param {number} semId - Gasto de despesas sem classificação
 * @return {ResumoGastos} Resumo no formato de somarGastos
 */
function gastos(porId: Record<string, number>, semId = 0): ResumoGastos {
  return {
    porClassificacao: new Map(
      Object.entries(porId).map(([id, total]) => [id, {total, quantidade: 1}])
    ),
    semId: {total: semId, quantidade: semId > 0 ? 1 : 0},
    valoresInvalidos: 0,
  };
}

/**
 * Planeja o fechamento com as mesmas leituras de index.ts e aplica as
 * gravações no estado (como a transação faria).
 * @param {Estado} estado - Banco em memória
 * @param {number} ano - Ano a fechar
 * @param {number} mes - Mês a fechar
 * @param {number} agora - Instante da execução
 * @param {ResumoGastos} g - Gastos do mês
 * @param {Record<string, number>} creditos - Crédito de receitas do mês
 * @return {PlanoFechamento} Plano aplicado
 */
function fechar(
  estado: Estado,
  ano: number,
  mes: number,
  agora: number,
  g: ResumoGastos,
  creditos?: Record<string, number>
): PlanoFechamento {
  const anterior = mesAnterior({ano, mes});
  const plano = planejarFechamento({
    ano,
    mes,
    agora,
    classificacoes: estado.classificacoes.map((c) => ({...c})),
    contas: new Map(
      Array.from(estado.contas, ([id, c]) => [id, {...c}])
    ),
    registros: Array.from(estado.fechamentos.values())
      .filter((r) => r.ano >= anterior.ano)
      .map((r) => ({...r})),
    existeAlgumRegistro: estado.fechamentos.size > 0,
    gastos: g,
    creditosReceitas: creditos ?
      new Map(Object.entries(creditos)) :
      undefined,
  });

  for (const r of plano.registros) {
    estado.fechamentos.set(idFechamento(r.classificacaoId, r.ano, r.mes), r);
  }
  for (const c of plano.contas) {
    estado.contas.set(c.classificacaoId, {
      ...estado.contas.get(c.classificacaoId),
      ...c,
    });
  }
  return plano;
}

/**
 * @param {Estado} estado - Banco em memória
 * @param {string} id - Classificação
 * @return {number | undefined} conta_corrente.saldo
 */
function saldo(estado: Estado, id: string): unknown {
  return estado.contas.get(id)?.saldo;
}

/**
 * @param {Estado} estado - Banco em memória
 * @param {string} id - Classificação
 * @param {number} ano - Ano
 * @param {number} mes - Mês
 * @return {RegistroFechamento | undefined} Registro gravado
 */
function registro(
  estado: Estado, id: string, ano: number, mes: number
): RegistroFechamento | undefined {
  return estado.fechamentos.get(idFechamento(id, ano, mes));
}

/**
 * Cópia profunda comparável do estado.
 * @param {Estado} estado - Banco em memória
 * @return {string} Estado serializado
 */
function foto(estado: Estado): string {
  return JSON.stringify({
    contas: Array.from(estado.contas),
    fechamentos: Array.from(estado.fechamentos),
  });
}

/**
 * Estado com novembro/2026 fechado no dia 1º de dezembro.
 * A: meta 500, saldo 500, gasto 200 -> 800
 * B: meta 300, saldo 300, gasto 350 -> 250
 * @return {Estado} Estado após o fechamento
 */
function novembroFechado(): Estado {
  const estado = estadoInicial({A: 500, B: 300}, {A: 500, B: 300});
  fechar(estado, 2026, 11, emBrasilia(2026, 12, 1, 3, 30),
    gastos({A: 200, B: 350}));
  return estado;
}

/**
 * Confirma que a chamada é recusada com failed-precondition.
 * @param {Function} fn - Chamada a executar
 * @param {RegExp} mensagem - Trecho esperado na mensagem
 */
function assertRecusado(fn: () => unknown, mensagem: RegExp): void {
  assert.throws(fn, (erro: unknown) => {
    assert.ok(erro instanceof ErroFechamento);
    assert.equal(erro.codigo, "failed-precondition");
    assert.match(erro.message, mensagem);
    return true;
  });
}

// ---------------------------------------------------------------------

describe("primeiro fechamento", () => {
  test("parte do saldo atual, desconta o gasto e credita a meta", () => {
    const estado = estadoInicial({A: 500, B: 300}, {A: 500, B: 300});
    const agora = emBrasilia(2026, 12, 1, 3, 30);

    const plano = fechar(estado, 2026, 11, agora, gastos({A: 200, B: 350}));

    assert.equal(plano.modo, "fechamento");
    assert.deepEqual(registro(estado, "A", 2026, 11), {
      classificacaoId: "A",
      ano: 2026,
      mes: 11,
      saldoInicial: 500,
      gasto: 200,
      metaCreditada: 500,
      // Campo novo: sem receitas, o crédito é 0.
      creditoReceitas: 0,
      saldoFinal: 800,
      fechadoEm: agora,
    });
    assert.equal(registro(estado, "B", 2026, 11)?.saldoFinal, 250);
    assert.equal(saldo(estado, "A"), 800);
    assert.equal(saldo(estado, "B"), 250);
    assert.equal(estado.contas.get("A")?.ultimoFechamento, agora);
  });

  test("arredonda em centavos", () => {
    const estado = estadoInicial({A: 0.3}, {A: 0.3});
    fechar(estado, 2026, 11, emBrasilia(2026, 12, 1),
      gastos({A: 0.1 + 0.2}));
    assert.equal(saldo(estado, "A"), 0.3);
  });

  test("classificação sem conta_corrente usa metaMensal como inicial", () => {
    const estado = estadoInicial({A: 500, C: 200}, {A: 500});

    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 1),
      gastos({C: 50}));

    const c = registro(estado, "C", 2026, 11);
    assert.equal(c?.saldoInicial, 200);
    assert.equal(c?.saldoFinal, 350);
    assert.equal(saldo(estado, "C"), 350);
    assert.ok(plano.avisos.some((a) => a.includes("C sem saldo")));
  });

  test("metaMensal ausente ou inválida conta como 0, com aviso", () => {
    const estado = estadoInicial(
      {A: undefined, B: "abc", C: -10},
      {A: 100, B: 100, C: 100}
    );

    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 1),
      gastos({A: 10}));

    assert.equal(registro(estado, "A", 2026, 11)?.metaCreditada, 0);
    assert.equal(saldo(estado, "A"), 90);
    assert.equal(saldo(estado, "B"), 100);
    assert.equal(saldo(estado, "C"), 100);
    assert.equal(
      plano.avisos.filter((a) => a.includes("metaMensal")).length, 3
    );
  });

  test("informa o total de despesas sem classificação", () => {
    const estado = estadoInicial({A: 500}, {A: 500});
    const g = gastos({A: 100, Removida: 40}, 25);

    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 1), g);

    assert.deepEqual(plano.semClassificacao, {total: 65, quantidade: 2});
    assert.equal(saldo(estado, "A"), 900);
  });
});

describe("reprocessamento", () => {
  test("sem mudança não altera nenhum saldo", () => {
    const estado = novembroFechado();
    const antes = estado.fechamentos.get(idFechamento("A", 2026, 11));
    const contasAntes = JSON.stringify(Array.from(estado.contas));

    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 5),
      gastos({A: 200, B: 350}));

    assert.equal(plano.modo, "reprocessamento");
    assert.equal(plano.contas.length, 0);
    assert.equal(JSON.stringify(Array.from(estado.contas)), contasAntes);
    const depois = registro(estado, "A", 2026, 11);
    assert.equal(depois?.saldoFinal, antes?.saldoFinal);
    assert.equal(depois?.saldoInicial, antes?.saldoInicial);
    assert.equal(depois?.reprocessadoEm, emBrasilia(2026, 12, 5));
  });

  test("duas vezes seguidas dá o mesmo resultado", () => {
    const estado = novembroFechado();
    const g = gastos({A: 260, B: 350});

    fechar(estado, 2026, 11, emBrasilia(2026, 12, 5), g);
    const primeira = {a: saldo(estado, "A"), b: saldo(estado, "B")};
    fechar(estado, 2026, 11, emBrasilia(2026, 12, 6), g);

    assert.deepEqual(primeira, {a: 740, b: 250});
    assert.deepEqual({a: saldo(estado, "A"), b: saldo(estado, "B")},
      primeira);
    assert.equal(registro(estado, "A", 2026, 11)?.saldoFinal, 740);
  });

  test("gasto alterado em mês antigo propaga o delta", () => {
    const estado = novembroFechado();
    // Dezembro: A 800 - 100 + 500 = 1200; B 250 - 0 + 300 = 550
    fechar(estado, 2026, 12, emBrasilia(2027, 1, 1, 3, 30),
      gastos({A: 100}));
    // Janeiro: A 1200 - 0 + 500 = 1700
    fechar(estado, 2027, 1, emBrasilia(2027, 2, 1, 3, 30), gastos({}));
    assert.equal(saldo(estado, "A"), 1700);

    // Despesa de 50 lançada depois em novembro.
    const plano = fechar(estado, 2026, 11, emBrasilia(2027, 2, 10),
      gastos({A: 250, B: 350}));

    assert.equal(plano.modo, "reprocessamento");
    assert.equal(registro(estado, "A", 2026, 11)?.gasto, 250);
    assert.equal(registro(estado, "A", 2026, 11)?.saldoFinal, 750);
    assert.equal(registro(estado, "A", 2026, 12)?.saldoInicial, 750);
    assert.equal(registro(estado, "A", 2026, 12)?.saldoFinal, 1150);
    assert.equal(registro(estado, "A", 2027, 1)?.saldoInicial, 1150);
    assert.equal(registro(estado, "A", 2027, 1)?.saldoFinal, 1650);
    assert.equal(saldo(estado, "A"), 1650);
    // B não mudou.
    assert.equal(saldo(estado, "B"), 850);
    assert.equal(registro(estado, "B", 2026, 12)?.saldoInicial, 250);
  });

  test("preserva ajuste manual feito em conta_corrente", () => {
    const estado = novembroFechado();
    estado.contas.set("A", {...estado.contas.get("A"), saldo: 1000});

    fechar(estado, 2026, 11, emBrasilia(2026, 12, 5),
      gastos({A: 210, B: 350}));

    assert.equal(saldo(estado, "A"), 990);
  });

  test("metaMensal alterada depois não afeta o reprocessamento", () => {
    const estado = novembroFechado();
    estado.classificacoes = [{id: "A", metaMensal: 900}, {id: "B",
      metaMensal: 300}];

    fechar(estado, 2026, 11, emBrasilia(2026, 12, 5),
      gastos({A: 200, B: 350}));

    assert.equal(registro(estado, "A", 2026, 11)?.metaCreditada, 500);
    assert.equal(registro(estado, "A", 2026, 11)?.saldoFinal, 800);
    assert.equal(saldo(estado, "A"), 800);
  });

  test("classificação criada depois é ignorada, com registro no log", () => {
    const estado = novembroFechado();
    estado.classificacoes.push({id: "D", metaMensal: 100});

    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 5),
      gastos({A: 200, B: 350, D: 30}));

    assert.equal(registro(estado, "D", 2026, 11), undefined);
    assert.equal(saldo(estado, "D"), undefined);
    assert.ok(plano.detalhes.some((d) => d.includes("D sem registro")));
  });
});

describe("recusas", () => {
  test("mês fechado pela versão antiga, sem registro", () => {
    const estado = estadoInicial({A: 500}, {A: 800});
    // Versão antiga fechou novembro no dia 1º de dezembro.
    estado.contas.set("A", {
      saldo: 800,
      ultimoFechamento: emBrasilia(2026, 12, 1, 3, 30),
    });
    const antes = foto(estado);

    assertRecusado(
      () => fechar(estado, 2026, 11, emBrasilia(2026, 12, 10), gastos({})),
      /versão anterior/
    );
    assertRecusado(
      () => fechar(estado, 2026, 10, emBrasilia(2026, 12, 10), gastos({})),
      /versão anterior/
    );
    assert.equal(foto(estado), antes);
  });

  test("após a versão antiga, o mês seguinte é aceito", () => {
    const estado = estadoInicial({A: 500}, {A: 800});
    estado.contas.set("A", {
      saldo: 800,
      ultimoFechamento: emBrasilia(2026, 12, 1, 3, 30),
    });

    fechar(estado, 2026, 12, emBrasilia(2027, 1, 1, 3, 30),
      gastos({A: 100}));

    assert.equal(saldo(estado, "A"), 1200);
    assert.equal(registro(estado, "A", 2026, 12)?.saldoInicial, 800);
  });

  test("mês fora de ordem", () => {
    const estado = novembroFechado();
    const antes = foto(estado);

    // Pula dezembro.
    assertRecusado(
      () => fechar(estado, 2027, 1, emBrasilia(2027, 2, 1), gastos({})),
      /Fora de ordem/
    );
    // Mês anterior ao primeiro fechado.
    assertRecusado(
      () => fechar(estado, 2026, 10, emBrasilia(2027, 2, 1), gastos({})),
      /fora de ordem/
    );
    assert.equal(foto(estado), antes);
  });

  test("sem histórico, só o mês imediatamente anterior ao atual", () => {
    const estado = estadoInicial({A: 500}, {A: 500});

    assertRecusado(
      () => fechar(estado, 2026, 10, emBrasilia(2026, 12, 3), gastos({})),
      /imediatamente anterior/
    );
    // Recuperação manual de novembro, após a agendada ter falhado.
    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 3),
      gastos({}));
    assert.equal(plano.modo, "fechamento");
  });

  test("mês em andamento ou futuro", () => {
    const estado = novembroFechado();
    const antes = foto(estado);

    assertRecusado(
      () => fechar(estado, 2026, 12, emBrasilia(2026, 12, 20), gastos({})),
      /ainda não terminou/
    );
    assertRecusado(
      () => fechar(estado, 2027, 3, emBrasilia(2026, 12, 20), gastos({})),
      /ainda não terminou/
    );
    assert.equal(foto(estado), antes);
  });
});

describe("virada de ano", () => {
  test("dezembro fecha em janeiro e janeiro segue a sequência", () => {
    const estado = novembroFechado();

    // 31/12 às 23h em Brasília já é 1º/01 em UTC: dezembro não terminou.
    assertRecusado(
      () => fechar(estado, 2026, 12, emBrasilia(2026, 12, 31, 23),
        gastos({})),
      /ainda não terminou/
    );

    fechar(estado, 2026, 12, emBrasilia(2027, 1, 1, 3, 30), gastos({A: 50}));
    assert.equal(registro(estado, "A", 2026, 12)?.saldoInicial, 800);
    assert.equal(saldo(estado, "A"), 1250);

    fechar(estado, 2027, 1, emBrasilia(2027, 2, 1, 3, 30), gastos({A: 250}));
    assert.equal(registro(estado, "A", 2027, 1)?.saldoInicial, 1250);
    assert.equal(saldo(estado, "A"), 1500);
  });

  test("mesNoFuso usa o horário de Brasília", () => {
    assert.deepEqual(
      mesNoFuso(Date.UTC(2027, 0, 1, 2, 0)), {ano: 2026, mes: 12}
    );
    assert.deepEqual(
      mesNoFuso(Date.UTC(2027, 0, 1, 3, 0)), {ano: 2027, mes: 1}
    );
  });
});

describe("períodos e gastos (mesmo resultado de antes)", () => {
  // O script de testes roda com TZ=UTC, como nas Cloud Functions.
  test("mês civil para fontes de débito", () => {
    assert.deepEqual(calcularPeriodo(2026, 12, null), {
      inicio: Date.UTC(2026, 11, 1),
      fim: Date.UTC(2027, 0, 1),
    });
  });

  test("ciclo de cartão usa o dia do mês e o do mês anterior", () => {
    assert.deepEqual(calcularPeriodoCiclo(2027, 1, 5, 28), {
      inicio: Date.UTC(2026, 11, 28),
      fim: Date.UTC(2027, 0, 5),
    });
  });

  test("filtra pelo ciclo do cartão e soma por classificação", () => {
    const fontes = [
      {id: "cartao", diaInicioCiclo: 10},
      {id: "conta", diaInicioCiclo: null},
    ];
    const periodos = new Map([
      ["cartao", calcularPeriodoCiclo(2026, 11, 10, 10)],
    ]);
    const fallback = calcularPeriodo(2026, 11, null);
    const despesas = [
      // Cartão: 10/10 a 09/11 entram.
      {classificacaoId: "A", fonteId: "cartao", valor: 10,
        data: Date.UTC(2026, 9, 10)},
      {classificacaoId: "A", fonteId: "cartao", valor: 20,
        data: Date.UTC(2026, 10, 10)},
      // Conta: só novembro.
      {classificacaoId: "A", fonteId: "conta", valor: 5,
        data: Date.UTC(2026, 9, 31)},
      {classificacaoId: "B", fonteId: "conta", valor: 7,
        data: Date.UTC(2026, 10, 30)},
      {classificacaoId: null, fonteId: "conta", valor: 3,
        data: Date.UTC(2026, 10, 2)},
      {classificacaoId: "B", fonteId: "conta", valor: "x",
        data: Date.UTC(2026, 10, 3)},
    ];

    const validas = filtrarDespesasDoPeriodo(
      despesas, fontes, periodos, fallback
    );
    const resumo = somarGastos(validas);

    assert.equal(validas.length, 4);
    assert.equal(resumo.porClassificacao.get("A")?.total, 10);
    assert.equal(resumo.porClassificacao.get("B")?.total, 7);
    assert.deepEqual(resumo.semId, {total: 3, quantidade: 1});
    assert.equal(resumo.valoresInvalidos, 1);
  });
});

// ---------------------------------------------------------------------
// Receitas e provisão de tributos
// ---------------------------------------------------------------------

describe("crédito de receitas", () => {
  test("entra no saldo final da classificação de tributos", () => {
    // T: meta fixa 100, saldo 100, pagou 80 e recebeu 450 de crédito.
    const estado = estadoInicial({A: 500, T: 100}, {A: 500, T: 100});
    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 1, 3, 30),
      gastos({A: 200, T: 80}), {T: 450});

    const t = registro(estado, "T", 2026, 11);
    assert.equal(t?.creditoReceitas, 450);
    // 100 - 80 + 450 + 100
    assert.equal(t?.saldoFinal, 570);
    assert.equal(saldo(estado, "T"), 570);
    assert.equal(registro(estado, "A", 2026, 11)?.creditoReceitas, 0);
    assert.equal(saldo(estado, "A"), 800);
    assert.equal(plano.avisos.length, 0);
  });

  test("crédito para classificação inexistente gera aviso", () => {
    const estado = estadoInicial({A: 500}, {A: 500});
    const plano = fechar(estado, 2026, 11, emBrasilia(2026, 12, 1),
      gastos({}), {X: 30});
    assert.ok(plano.avisos.some((a) => a.includes("X, que não existe")));
    assert.equal(saldo(estado, "A"), 1000);
  });

  test("receita alterada: reprocessar propaga o delta", () => {
    const estado = estadoInicial({T: 100}, {T: 100});
    fechar(estado, 2026, 11, emBrasilia(2026, 12, 1, 3, 30),
      gastos({T: 0}), {T: 300});
    // Novembro: 100 + 300 + 100 = 500. Dezembro: 500 - 50 + 0 + 100 = 550.
    fechar(estado, 2026, 12, emBrasilia(2027, 1, 1, 3, 30),
      gastos({T: 50}), {});
    assert.equal(saldo(estado, "T"), 550);

    // A receita de novembro foi corrigida: tributos de 300 para 360.
    const plano = fechar(estado, 2026, 11, emBrasilia(2027, 1, 10),
      gastos({T: 0}), {T: 360});

    assert.equal(plano.modo, "reprocessamento");
    const nov = registro(estado, "T", 2026, 11);
    assert.equal(nov?.creditoReceitas, 360);
    assert.equal(nov?.saldoInicial, 100);
    assert.equal(nov?.metaCreditada, 100);
    assert.equal(nov?.saldoFinal, 560);
    assert.equal(registro(estado, "T", 2026, 12)?.saldoInicial, 560);
    assert.equal(registro(estado, "T", 2026, 12)?.saldoFinal, 610);
    assert.equal(saldo(estado, "T"), 610);
  });

  test("reprocessar duas vezes sem mudança não altera nada", () => {
    const estado = estadoInicial({T: 100}, {T: 100});
    fechar(estado, 2026, 11, emBrasilia(2026, 12, 1, 3, 30),
      gastos({T: 20}), {T: 300});
    const antes = JSON.stringify(Array.from(estado.contas));

    const p1 = fechar(estado, 2026, 11, emBrasilia(2026, 12, 2),
      gastos({T: 20}), {T: 300});
    const p2 = fechar(estado, 2026, 11, emBrasilia(2026, 12, 3),
      gastos({T: 20}), {T: 300});

    assert.equal(p1.contas.length, 0);
    assert.equal(p2.contas.length, 0);
    assert.equal(JSON.stringify(Array.from(estado.contas)), antes);
    assert.equal(registro(estado, "T", 2026, 11)?.saldoFinal, 480);
  });

  test("registro antigo sem creditoReceitas vale 0", () => {
    const antigo = lerRegistroFechamento("T_2026_11", {
      classificacaoId: "T", ano: 2026, mes: 11, saldoInicial: 100,
      gasto: 20, metaCreditada: 100, saldoFinal: 180, fechadoEm: 1,
    });
    assert.equal(antigo.creditoReceitas, 0);

    const estado = estadoInicial({T: 100}, {T: 180});
    estado.fechamentos.set("T_2026_11", antigo);

    // Sem receitas: nada muda.
    const semMudanca = fechar(estado, 2026, 11, emBrasilia(2026, 12, 5),
      gastos({T: 20}));
    assert.equal(semMudanca.contas.length, 0);
    assert.equal(saldo(estado, "T"), 180);

    // Receita lançada depois: o crédito entra pelo reprocessamento.
    fechar(estado, 2026, 11, emBrasilia(2026, 12, 6),
      gastos({T: 20}), {T: 45.5});
    assert.equal(registro(estado, "T", 2026, 11)?.creditoReceitas, 45.5);
    assert.equal(saldo(estado, "T"), 225.5);
  });

  test("registro com creditoReceitas inválido é recusado", () => {
    assertRecusado(() => lerRegistroFechamento("T_2026_11", {
      classificacaoId: "T", ano: 2026, mes: 11, saldoInicial: 100,
      gasto: 20, metaCreditada: 100, saldoFinal: 180, fechadoEm: 1,
      creditoReceitas: "abc",
    }), /creditoReceitas/);
  });

  test("soma por classificação só as receitas do mês em Brasília", () => {
    const creditos = somarCreditosReceitas([
      {id: "r1", data: emBrasilia(2026, 11, 1, 0), valorTributos: 100.1,
        classificacaoTributosId: "T"},
      {id: "r2", data: emBrasilia(2026, 11, 30, 0), valorTributos: 0.2,
        classificacaoTributosId: "T"},
      // 01/12 00:00 em Brasília: dezembro, mesmo sendo 30/11 em outro fuso.
      {id: "r3", data: emBrasilia(2026, 12, 1, 0), valorTributos: 999,
        classificacaoTributosId: "T"},
      {id: "r4", data: emBrasilia(2026, 10, 31, 0), valorTributos: 999,
        classificacaoTributosId: "T"},
      {id: "r5", data: emBrasilia(2026, 11, 10, 0), valorTributos: 0,
        classificacaoTributosId: null},
      {id: "r6", data: emBrasilia(2026, 11, 10, 0), valorTributos: 7,
        classificacaoTributosId: "U"},
    ], {ano: 2026, mes: 11});

    assert.deepEqual(Array.from(creditos.porClassificacao), [
      ["T", 100.3], ["U", 7],
    ]);
    assert.equal(creditos.avisos.length, 0);
  });
});

describe("ressarcimentos", () => {
  test("soma por classificação só os do mês em Brasília, com avisos", () => {
    const r = somarRessarcimentos([
      {id: "a", data: emBrasilia(2027, 1, 31, 0), valor: 300.1,
        classificacaoId: "L"},
      {id: "b", data: emBrasilia(2027, 1, 2, 0), valor: 0.2,
        classificacaoId: "L"},
      {id: "c", data: emBrasilia(2027, 2, 1, 0), valor: 999,
        classificacaoId: "L"},
      {id: "d", data: emBrasilia(2027, 1, 5, 0), valor: 10,
        classificacaoId: null},
      {id: "e", data: emBrasilia(2027, 1, 5, 0), valor: "x",
        classificacaoId: "L"},
    ], {ano: 2027, mes: 1});

    assert.deepEqual(Array.from(r.porClassificacao), [["L", 300.3]]);
    assert.equal(r.avisos.length, 2);
    assert.ok(r.avisos[0].startsWith("Ressarcimento d sem classificacaoId"));
    assert.ok(r.avisos[1].startsWith("Ressarcimento e com valor inválido"));
  });

  test("somados ao crédito das receitas por classificação", () => {
    const total = somarCreditos(
      new Map([["T", 100.1], ["L", 1]]),
      new Map([["L", 0.2], ["X", 5]])
    );
    assert.deepEqual(Array.from(total), [["T", 100.1], ["L", 1.2], ["X", 5]]);
  });

  test("gasto ressarcido no mês zera o saldo da classificação", () => {
    // L: meta 0, saldo 0; gastou 543 e foi ressarcida em 543.
    const estado = estadoInicial({L: 0}, {L: 0});
    fechar(estado, 2027, 1, emBrasilia(2027, 2, 1, 3, 30),
      gastos({L: 543}), {L: 543});
    assert.equal(registro(estado, "L", 2027, 1)?.creditoReceitas, 543);
    assert.equal(saldo(estado, "L"), 0);
  });

  test("ressarcido no mês seguinte: negativo em M, zera em M+1", () => {
    const estado = estadoInicial({L: 0}, {L: 0});
    fechar(estado, 2027, 1, emBrasilia(2027, 2, 1, 3, 30),
      gastos({L: 250}));
    assert.equal(saldo(estado, "L"), -250);
    fechar(estado, 2027, 2, emBrasilia(2027, 3, 1, 3, 30),
      gastos({L: 0}), {L: 250});
    assert.equal(saldo(estado, "L"), 0);
  });
});

describe("meta vigente", () => {
  const ajustes = [
    {aPartirDe: "2027-03", valor: 700},
    {aPartirDe: "2027-01", valor: 600},
    {aPartirDe: "inválido", valor: 1},
    {aPartirDe: "2026-12", valor: "x"},
  ];

  test("sem ajustes vale a metaMensal", () => {
    assert.equal(metaVigente(500, undefined, {ano: 2026, mes: 12}), 500);
    assert.equal(metaVigente(500, [], {ano: 2026, mes: 12}), 500);
  });

  test("usa o ajuste com o maior aPartirDe até o mês", () => {
    assert.equal(metaVigente(500, ajustes, {ano: 2026, mes: 12}), 500);
    assert.equal(metaVigente(500, ajustes, {ano: 2027, mes: 1}), 600);
    assert.equal(metaVigente(500, ajustes, {ano: 2027, mes: 2}), 600);
    assert.equal(metaVigente(500, ajustes, {ano: 2027, mes: 3}), 700);
    assert.equal(metaVigente(500, ajustes, {ano: 2028, mes: 1}), 700);
  });

  test("fechamento de dezembro credita a meta de janeiro", () => {
    const estado = estadoInicial({A: 500}, {A: 500});
    estado.classificacoes[0].ajustesMeta = [
      {aPartirDe: "2027-01", valor: 650},
    ];

    fechar(estado, 2026, 12, emBrasilia(2027, 1, 1, 3, 30),
      gastos({A: 100}));

    const dez = registro(estado, "A", 2026, 12);
    assert.equal(dez?.metaCreditada, 650);
    assert.equal(dez?.saldoFinal, 1050);
  });

  test("sem conta_corrente, o saldo inicial é a meta do próprio mês", () => {
    const estado = estadoInicial({A: 500}, {});
    estado.classificacoes[0].ajustesMeta = [
      {aPartirDe: "2026-12", valor: 800},
    ];

    fechar(estado, 2026, 11, emBrasilia(2026, 12, 1, 3, 30), gastos({}));

    const nov = registro(estado, "A", 2026, 11);
    assert.equal(nov?.saldoInicial, 500);
    assert.equal(nov?.metaCreditada, 800);
  });
});

// ---------------------------------------------------------------------
// Ciclo dos cartões. Os mesmos casos estão em CiclosCartaoTest.kt.
// ---------------------------------------------------------------------

/**
 * @param {number} instante - Instante em ms (TZ=UTC nos testes)
 * @return {string} Data "AAAA-MM-DD"
 */
function dataIso(instante: number): string {
  return new Date(instante).toISOString().slice(0, 10);
}

describe("ciclo dos cartões (mesmos casos do app)", () => {
  // [ano, mes, diaFim (dia de M), diaInicio (dia de M-1), início, fim]
  // O fim é exclusivo: a fatura termina no dia anterior.
  const casos: [number, number, number, number, string, string][] = [
    [2027, 1, 5, 28, "2026-12-28", "2027-01-05"],
    [2026, 11, 10, 10, "2026-10-10", "2026-11-10"],
    [2027, 1, 15, 15, "2026-12-15", "2027-01-15"],
    [2027, 2, 31, 31, "2027-01-31", "2027-02-28"],
    [2027, 3, 30, 30, "2027-02-28", "2027-03-30"],
    [2027, 3, 31, 29, "2027-02-28", "2027-03-31"],
    [2028, 2, 30, 30, "2028-01-30", "2028-02-29"],
    [2028, 3, 29, 29, "2028-02-29", "2028-03-29"],
    [2027, 5, 31, 31, "2027-04-30", "2027-05-31"],
  ];

  for (const [ano, mes, diaFim, diaInicio, inicio, fim] of casos) {
    test(`${mes}/${ano} com dias ${diaInicio} e ${diaFim}`, () => {
      const p = calcularPeriodoCiclo(ano, mes, diaFim, diaInicio);
      assert.equal(dataIso(p.inicio), inicio);
      assert.equal(dataIso(p.fim), fim);
    });
  }

  test("dias de 1 a 28 continuam com o resultado de antes", () => {
    for (let dia = 1; dia <= 28; dia++) {
      for (const [ano, mes] of [[2026, 1], [2026, 3], [2027, 1], [2028, 3]]) {
        const p = calcularPeriodoCiclo(ano, mes, dia, dia);
        assert.equal(p.fim, Date.UTC(ano, mes - 1, dia));
        assert.equal(p.inicio, Date.UTC(ano, mes - 2, dia));
      }
    }
  });

  test("faturas seguidas não repetem nem pulam dia", () => {
    const dias = [31, 30, 5, 29, 31];
    let anterior = calcularPeriodoCiclo(2027, 1, dias[0], 20);
    for (let i = 1; i < dias.length; i++) {
      const atual = calcularPeriodoCiclo(2027, 1 + i, dias[i], dias[i - 1]);
      assert.equal(atual.inicio, anterior.fim);
      anterior = atual;
    }
  });

  test("débito com dia de ciclo também usa o último dia do mês", () => {
    assert.equal(dataIso(calcularPeriodo(2027, 2, 31).fim), "2027-02-28");
  });

  test("meses sem documento usam o último dia conhecido", () => {
    const historico = [
      {ano: 2026, mes: 10, diaInicioCiclo: 10},
      {ano: 2027, mes: 1, diaInicioCiclo: 5},
    ];
    const dia = (ano: number, mes: number) =>
      diaCicloVigente(historico, 20, {ano, mes});

    assert.equal(dia(2026, 9), 20);
    assert.equal(dia(2026, 10), 10);
    assert.equal(dia(2026, 12), 10);
    assert.equal(dia(2027, 1), 5);
    assert.equal(dia(2027, 6), 5);
  });
});
