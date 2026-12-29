/**
 * Cálculo do fechamento mensal, em funções puras (sem Firestore), para
 * poder ser testado isoladamente. O acesso ao banco fica em index.ts.
 *
 * CONVENÇÃO DO SALDO
 * conta_corrente.saldo é o valor disponível para o mês em aberto, já com a
 * meta desse mês incluída (é assim que o painel do app compara totalGasto
 * com saldoDisponivel). Portanto, fechar o mês M significa:
 *
 *   saldoFinal = saldoInicial(M) - gasto(M) + metaCreditada
 *
 * metaCreditada é a metaMensal vigente no momento do fechamento e se
 * refere ao mês M+1. O saldoFinal de M é o saldoInicial de M+1.
 *
 * HISTÓRICO
 * Cada fechamento grava um documento por classificação e mês na coleção
 * "fechamentos" (id "{classificacaoId}_{ano}_{mes com 2 dígitos}"). Isso
 * torna o reprocessamento idempotente: em vez de partir do saldo atual e
 * aplicar o mês de novo, ele recalcula só o gasto e propaga a diferença.
 */

export const FUSO_PADRAO = "America/Sao_Paulo";

export interface MesAno {
  ano: number;
  mes: number; // 1..12
}

export interface Periodo {
  inicio: number;
  fim: number;
}

export interface FonteFechamento {
  id: string;
  diaInicioCiclo: number | null;
}

export interface DespesaFechamento {
  classificacaoId: string | null;
  fonteId: string | null;
  valor: unknown;
  data: number;
}

export interface ClassificacaoFechamento {
  id: string;
  metaMensal: unknown;
}

export interface ContaCorrente {
  saldo?: unknown;
  ultimoFechamento?: unknown;
}

export interface RegistroFechamento {
  classificacaoId: string;
  ano: number;
  mes: number;
  saldoInicial: number;
  gasto: number;
  metaCreditada: number;
  saldoFinal: number;
  fechadoEm: number;
  reprocessadoEm?: number;
}

/** Gravação (merge) em conta_corrente/{classificacaoId}. */
export interface GravacaoConta {
  classificacaoId: string;
  saldo: number;
  /** Só no primeiro fechamento; o reprocessamento não mexe nele. */
  ultimoFechamento?: number;
}

export interface GastoAgregado {
  total: number;
  quantidade: number;
}

export interface ResumoGastos {
  /** Gasto por classificacaoId informado na despesa. */
  porClassificacao: Map<string, GastoAgregado>;
  /** Despesas com classificacaoId nulo ou vazio. */
  semId: GastoAgregado;
  /** Despesas com valor não numérico (contadas como 0). */
  valoresInvalidos: number;
}

export interface EntradaFechamento {
  ano: number;
  mes: number;
  /** Instante da execução, em ms. */
  agora: number;
  fuso?: string;
  classificacoes: ClassificacaoFechamento[];
  /** conta_corrente por id do documento (= classificacaoId). */
  contas: Map<string, ContaCorrente>;
  /**
   * Registros de "fechamentos" a partir do mês anterior a M, inclusive
   * (pode conter registros mais antigos; eles são ignorados).
   */
  registros: RegistroFechamento[];
  /** Se existe qualquer registro em "fechamentos", de qualquer mês. */
  existeAlgumRegistro: boolean;
  gastos: ResumoGastos;
}

export interface PlanoFechamento {
  modo: "fechamento" | "reprocessamento";
  /** Documentos completos a gravar em "fechamentos". */
  registros: RegistroFechamento[];
  contas: GravacaoConta[];
  semClassificacao: GastoAgregado;
  avisos: string[];
  detalhes: string[];
}

export type CodigoErroFechamento = "failed-precondition" | "invalid-argument";

/** Erro de regra de negócio; index.ts converte em HttpsError. */
export class ErroFechamento extends Error {
  readonly codigo: CodigoErroFechamento;

  /**
   * @param {CodigoErroFechamento} codigo - Código para o HttpsError
   * @param {string} mensagem - Mensagem para quem chamou
   */
  constructor(codigo: CodigoErroFechamento, mensagem: string) {
    super(mensagem);
    this.name = "ErroFechamento";
    this.codigo = codigo;
  }
}

// ---------------------------------------------------------------------
// Utilidades de valores e meses
// ---------------------------------------------------------------------

/**
 * Arredonda para centavos, evitando resíduos de ponto flutuante.
 * @param {number} valor - Valor em reais
 * @return {number} Valor arredondado em 2 casas
 */
export function arredondar(valor: number): number {
  return Math.round(valor * 100) / 100;
}

/**
 * @param {unknown} valor - Valor lido do Firestore
 * @return {boolean} Se é um número finito
 */
function ehNumero(valor: unknown): valor is number {
  return typeof valor === "number" && Number.isFinite(valor);
}

/**
 * @param {MesAno} m - Mês de referência
 * @return {MesAno} Mês seguinte
 */
export function mesSeguinte(m: MesAno): MesAno {
  return m.mes === 12 ?
    {ano: m.ano + 1, mes: 1} :
    {ano: m.ano, mes: m.mes + 1};
}

/**
 * @param {MesAno} m - Mês de referência
 * @return {MesAno} Mês anterior
 */
export function mesAnterior(m: MesAno): MesAno {
  return m.mes === 1 ?
    {ano: m.ano - 1, mes: 12} :
    {ano: m.ano, mes: m.mes - 1};
}

/**
 * @param {MesAno} a - Primeiro mês
 * @param {MesAno} b - Segundo mês
 * @return {number} Negativo se a < b, zero se iguais, positivo se a > b
 */
export function compararMes(a: MesAno, b: MesAno): number {
  return (a.ano * 12 + a.mes) - (b.ano * 12 + b.mes);
}

/**
 * @param {MesAno} m - Mês
 * @return {string} Mês no formato "MM/AAAA"
 */
export function formatarMes(m: MesAno): string {
  return `${String(m.mes).padStart(2, "0")}/${m.ano}`;
}

/**
 * Mês civil de um instante em um fuso horário.
 * @param {number} instante - Instante em ms
 * @param {string} fuso - Fuso IANA (padrão America/Sao_Paulo)
 * @return {MesAno} Ano e mês nesse fuso
 */
export function mesNoFuso(
  instante: number,
  fuso: string = FUSO_PADRAO
): MesAno {
  const partes = new Intl.DateTimeFormat("en-US", {
    timeZone: fuso,
    year: "numeric",
    month: "numeric",
  }).formatToParts(new Date(instante));

  const ano = Number(partes.find((p) => p.type === "year")?.value);
  const mes = Number(partes.find((p) => p.type === "month")?.value);
  return {ano, mes};
}

/**
 * @param {string} classificacaoId - Id da classificação
 * @param {number} ano - Ano
 * @param {number} mes - Mês (1..12)
 * @return {string} Id do documento em "fechamentos"
 */
export function idFechamento(
  classificacaoId: string,
  ano: number,
  mes: number
): string {
  return `${classificacaoId}_${ano}_${String(mes).padStart(2, "0")}`;
}

// ---------------------------------------------------------------------
// Períodos e gastos (mesmas regras de antes da extração)
// ---------------------------------------------------------------------

/**
 * Calcula o período de início e fim para um mês/fonte usando um único dia
 * (sem histórico). Usado para fontes de débito (diaInicioCiclo nulo).
 * Usa o fuso do processo (UTC nas Cloud Functions), como antes.
 * @param {number} ano - Ano do período
 * @param {number} mes - Mês do período (1..12)
 * @param {number | null} diaInicioCiclo - Dia de início do ciclo da fonte
 * @return {Periodo} Período calculado em milissegundos
 */
export function calcularPeriodo(
  ano: number,
  mes: number,
  diaInicioCiclo: number | null
): Periodo {
  const inicioDate = new Date();
  const fimDate = new Date();

  if (diaInicioCiclo == null) {
    inicioDate.setFullYear(ano, mes - 1, 1);
    inicioDate.setHours(0, 0, 0, 0);

    fimDate.setTime(inicioDate.getTime());
    fimDate.setMonth(fimDate.getMonth() + 1);
  } else {
    fimDate.setFullYear(ano, mes - 1, diaInicioCiclo);
    fimDate.setHours(0, 0, 0, 0);

    inicioDate.setTime(fimDate.getTime());
    inicioDate.setMonth(inicioDate.getMonth() - 1);
  }

  return {inicio: inicioDate.getTime(), fim: fimDate.getTime()};
}

/**
 * Período de um ciclo de cartão a partir dos dias do histórico: o dia do
 * PRÓPRIO mês fecha o ciclo e o dia do mês ANTERIOR abre.
 * @param {number} ano - Ano do período
 * @param {number} mes - Mês do período (1..12)
 * @param {number} diaFim - diaInicioCiclo registrado para ano/mes
 * @param {number} diaInicio - diaInicioCiclo registrado no mês anterior
 * @return {Periodo} Período calculado
 */
export function calcularPeriodoCiclo(
  ano: number,
  mes: number,
  diaFim: number,
  diaInicio: number
): Periodo {
  const fimDate = new Date();
  fimDate.setFullYear(ano, mes - 1, diaFim);
  fimDate.setHours(0, 0, 0, 0);

  const inicioDate = new Date();
  inicioDate.setTime(fimDate.getTime());
  inicioDate.setMonth(inicioDate.getMonth() - 1);
  inicioDate.setDate(diaInicio);
  inicioDate.setHours(0, 0, 0, 0);

  return {inicio: inicioDate.getTime(), fim: fimDate.getTime()};
}

/**
 * Intervalo único que cobre todos os períodos, para uma só consulta.
 * @param {Map<string, Periodo>} periodosPorFonte - Ciclos dos cartões
 * @param {Periodo} periodoFallback - Mês civil
 * @return {Periodo} Menor início e maior fim
 */
export function intervaloDeBusca(
  periodosPorFonte: Map<string, Periodo>,
  periodoFallback: Periodo
): Periodo {
  const todos = Array.from(periodosPorFonte.values());
  if (todos.length === 0) return periodoFallback;
  return {
    inicio: Math.min(...todos.map((p) => p.inicio)),
    fim: Math.max(...todos.map((p) => p.fim)),
  };
}

/**
 * Mantém só as despesas dentro do período da sua fonte: o ciclo, para
 * cartões; o mês civil, para as demais (ou fonte desconhecida).
 * @param {DespesaFechamento[]} despesas - Despesas do intervalo global
 * @param {FonteFechamento[]} fontes - Fontes cadastradas
 * @param {Map<string, Periodo>} periodosPorFonte - Período por fonte
 * @param {Periodo} periodoFallback - Mês civil
 * @return {DespesaFechamento[]} Despesas que pertencem ao mês
 */
export function filtrarDespesasDoPeriodo<T extends DespesaFechamento>(
  despesas: T[],
  fontes: FonteFechamento[],
  periodosPorFonte: Map<string, Periodo>,
  periodoFallback: Periodo
): T[] {
  return despesas.filter((despesa) => {
    const fonte = fontes.find((f) => f.id === despesa.fonteId);

    const periodo = fonte?.diaInicioCiclo != null ?
      periodosPorFonte.get(fonte.id) ?? periodoFallback :
      periodoFallback;

    return despesa.data >= periodo.inicio &&
      despesa.data < periodo.fim;
  });
}

/**
 * Soma os gastos por classificacaoId.
 * @param {DespesaFechamento[]} despesas - Despesas já filtradas
 * @return {ResumoGastos} Totais por classificação e sem classificação
 */
export function somarGastos(despesas: DespesaFechamento[]): ResumoGastos {
  const porClassificacao = new Map<string, GastoAgregado>();
  const semId: GastoAgregado = {total: 0, quantidade: 0};
  let valoresInvalidos = 0;

  for (const despesa of despesas) {
    let valor = 0;
    if (ehNumero(despesa.valor)) {
      valor = despesa.valor;
    } else {
      valoresInvalidos++;
    }

    const id = despesa.classificacaoId;
    const alvo = id ?
      porClassificacao.get(id) ?? {total: 0, quantidade: 0} :
      semId;
    alvo.total += valor;
    alvo.quantidade++;
    if (id) porClassificacao.set(id, alvo);
  }

  return {porClassificacao, semId, valoresInvalidos};
}

// ---------------------------------------------------------------------
// Planejamento do fechamento
// ---------------------------------------------------------------------

/**
 * Decide o que gravar para fechar (ou reprocessar) o mês informado.
 * Não acessa o banco: recebe o estado lido e devolve as gravações.
 *
 * - Se já existe registro de M: reprocessamento. Mantém saldoInicial e
 *   metaCreditada gravados, recalcula gasto e saldoFinal e soma a
 *   diferença (delta) aos registros posteriores e ao conta_corrente.saldo.
 * - Senão: primeiro fechamento de M, que só é aceito se M já terminou e
 *   é o mês seguinte ao último fechado.
 * @param {EntradaFechamento} e - Estado atual
 * @return {PlanoFechamento} Gravações a fazer e mensagens de log
 */
export function planejarFechamento(e: EntradaFechamento): PlanoFechamento {
  const fuso = e.fuso ?? FUSO_PADRAO;
  const alvo: MesAno = {ano: e.ano, mes: e.mes};

  if (
    !Number.isInteger(e.ano) || !Number.isInteger(e.mes) ||
    e.mes < 1 || e.mes > 12
  ) {
    throw new ErroFechamento(
      "invalid-argument",
      "Informe 'ano' e 'mes' (1 a 12) inteiros."
    );
  }

  const mesAtual = mesNoFuso(e.agora, fuso);
  if (compararMes(alvo, mesAtual) >= 0) {
    throw new ErroFechamento(
      "failed-precondition",
      `O mês ${formatarMes(alvo)} ainda não terminou ` +
      `(mês atual: ${formatarMes(mesAtual)}).`
    );
  }

  const idsClassificacoes = new Set(e.classificacoes.map((c) => c.id));
  const semClassificacao: GastoAgregado = {
    total: e.gastos.semId.total,
    quantidade: e.gastos.semId.quantidade,
  };
  for (const [id, g] of e.gastos.porClassificacao) {
    if (!idsClassificacoes.has(id)) {
      semClassificacao.total += g.total;
      semClassificacao.quantidade += g.quantidade;
    }
  }
  semClassificacao.total = arredondar(semClassificacao.total);

  const avisos: string[] = [];
  if (e.gastos.valoresInvalidos > 0) {
    avisos.push(
      `${e.gastos.valoresInvalidos} despesa(s) com valor inválido ` +
      "foram contadas como 0."
    );
  }

  const registrosDoMes = e.registros.filter(
    (r) => compararMes(r, alvo) === 0
  );

  const base = {semClassificacao, avisos};
  return registrosDoMes.length > 0 ?
    planejarReprocessamento(e, alvo, registrosDoMes, base) :
    planejarPrimeiroFechamento(e, alvo, fuso, base);
}

/**
 * @param {EntradaFechamento} e - Estado atual
 * @param {MesAno} alvo - Mês a fechar
 * @param {RegistroFechamento[]} registrosDoMes - Registros existentes de M
 * @param {object} base - Campos comuns do plano
 * @return {PlanoFechamento} Plano de reprocessamento
 */
function planejarReprocessamento(
  e: EntradaFechamento,
  alvo: MesAno,
  registrosDoMes: RegistroFechamento[],
  base: {semClassificacao: GastoAgregado; avisos: string[]}
): PlanoFechamento {
  const registros: RegistroFechamento[] = [];
  const contas: GravacaoConta[] = [];
  const detalhes: string[] = [];
  const avisos = base.avisos;

  for (const classificacao of e.classificacoes) {
    const id = classificacao.id;
    const atual = registrosDoMes.find((r) => r.classificacaoId === id);

    if (!atual) {
      detalhes.push(
        `Classificação ${id} sem registro em ${formatarMes(alvo)} ` +
        "(provavelmente criada depois): ignorada no reprocessamento."
      );
      continue;
    }

    const gasto = arredondar(e.gastos.porClassificacao.get(id)?.total ?? 0);
    const saldoFinal = arredondar(
      atual.saldoInicial - gasto + atual.metaCreditada
    );
    const delta = arredondar(saldoFinal - atual.saldoFinal);

    registros.push({...atual, gasto, saldoFinal, reprocessadoEm: e.agora});

    detalhes.push(
      `Classificação ${id}: gasto ${atual.gasto} -> ${gasto} | ` +
      `saldo final ${atual.saldoFinal} -> ${saldoFinal} | delta=${delta}`
    );

    if (delta === 0) continue;

    const posteriores = e.registros
      .filter((r) => r.classificacaoId === id && compararMes(r, alvo) > 0)
      .sort(compararMes);

    for (const p of posteriores) {
      registros.push({
        ...p,
        saldoInicial: arredondar(p.saldoInicial + delta),
        saldoFinal: arredondar(p.saldoFinal + delta),
      });
    }

    const saldoConta = e.contas.get(id)?.saldo;
    if (ehNumero(saldoConta)) {
      contas.push({classificacaoId: id, saldo: arredondar(saldoConta + delta)});
    } else {
      const ultimo = registros[registros.length - 1];
      avisos.push(
        `Classificação ${id} sem saldo em conta_corrente: ` +
        `gravando o saldo final do último fechamento (${ultimo.saldoFinal}).`
      );
      contas.push({classificacaoId: id, saldo: ultimo.saldoFinal});
    }
  }

  for (const r of registrosDoMes) {
    if (!e.classificacoes.some((c) => c.id === r.classificacaoId)) {
      detalhes.push(
        `Registro de ${r.classificacaoId} em ${formatarMes(alvo)} ` +
        "pertence a uma classificação que não existe mais: ignorado."
      );
    }
  }

  return {
    modo: "reprocessamento",
    registros,
    contas,
    semClassificacao: base.semClassificacao,
    avisos,
    detalhes,
  };
}

/**
 * @param {EntradaFechamento} e - Estado atual
 * @param {MesAno} alvo - Mês a fechar
 * @param {string} fuso - Fuso usado para interpretar ultimoFechamento
 * @param {object} base - Campos comuns do plano
 * @return {PlanoFechamento} Plano do primeiro fechamento
 */
function planejarPrimeiroFechamento(
  e: EntradaFechamento,
  alvo: MesAno,
  fuso: string,
  base: {semClassificacao: GastoAgregado; avisos: string[]}
): PlanoFechamento {
  validarOrdem(e, alvo, fuso);

  const registros: RegistroFechamento[] = [];
  const contas: GravacaoConta[] = [];
  const detalhes: string[] = [];
  const avisos = base.avisos;

  for (const classificacao of e.classificacoes) {
    const id = classificacao.id;

    let meta = 0;
    if (ehNumero(classificacao.metaMensal) && classificacao.metaMensal >= 0) {
      meta = classificacao.metaMensal;
    } else {
      avisos.push(
        `Classificação ${id} com metaMensal ausente ou inválida ` +
        `(${String(classificacao.metaMensal)}): usando 0.`
      );
    }

    const saldoConta = e.contas.get(id)?.saldo;
    let saldoInicial: number;
    if (ehNumero(saldoConta)) {
      saldoInicial = saldoConta;
    } else {
      saldoInicial = meta;
      avisos.push(
        `Classificação ${id} sem saldo em conta_corrente: ` +
        `usando a metaMensal (${meta}) como saldo inicial.`
      );
    }

    const gasto = arredondar(e.gastos.porClassificacao.get(id)?.total ?? 0);
    const saldoFinal = arredondar(saldoInicial - gasto + meta);

    registros.push({
      classificacaoId: id,
      ano: alvo.ano,
      mes: alvo.mes,
      saldoInicial,
      gasto,
      metaCreditada: meta,
      saldoFinal,
      fechadoEm: e.agora,
    });
    contas.push({
      classificacaoId: id,
      saldo: saldoFinal,
      ultimoFechamento: e.agora,
    });

    detalhes.push(
      `Classificação ${id}: saldo inicial=${saldoInicial} | ` +
      `gasto=${gasto} | meta creditada=${meta} | saldo final=${saldoFinal}`
    );
  }

  return {
    modo: "fechamento",
    registros,
    contas,
    semClassificacao: base.semClassificacao,
    avisos,
    detalhes,
  };
}

/**
 * Garante que um fechamento novo seja o mês seguinte ao último fechado.
 * @param {EntradaFechamento} e - Estado atual
 * @param {MesAno} alvo - Mês a fechar (sem registro)
 * @param {string} fuso - Fuso usado para interpretar ultimoFechamento
 */
function validarOrdem(
  e: EntradaFechamento,
  alvo: MesAno,
  fuso: string
): void {
  const posteriores = e.registros.filter((r) => compararMes(r, alvo) > 0);
  if (posteriores.length > 0) {
    const ultimo = posteriores.reduce(
      (a, b) => (compararMes(a, b) >= 0 ? a : b)
    );
    throw new ErroFechamento(
      "failed-precondition",
      `O mês ${formatarMes(alvo)} não tem histórico de fechamento, mas ` +
      `meses posteriores já foram fechados (último: ${formatarMes(ultimo)}). ` +
      "Não é possível fechá-lo fora de ordem."
    );
  }

  const anterior = mesAnterior(alvo);
  const temAnterior = e.registros.some(
    (r) => compararMes(r, anterior) === 0
  );
  if (temAnterior) return;

  if (e.existeAlgumRegistro) {
    throw new ErroFechamento(
      "failed-precondition",
      `Fora de ordem: ${formatarMes(anterior)} ainda não foi fechado. ` +
      "Feche os meses em sequência."
    );
  }

  // Sem nenhum registro: pode ter havido fechamentos da versão antiga,
  // que só deixavam conta_corrente.ultimoFechamento.
  const ultimos = Array.from(e.contas.values())
    .map((c) => c.ultimoFechamento)
    .filter(ehNumero);

  if (ultimos.length > 0) {
    const mesUltimo = mesNoFuso(Math.max(...ultimos), fuso);

    if (compararMes(mesUltimo, alvo) > 0) {
      throw new ErroFechamento(
        "failed-precondition",
        `O mês ${formatarMes(alvo)} já foi fechado pela versão anterior, ` +
        "que não guardava histórico. Ele não pode ser reprocessado " +
        "automaticamente; se precisar, ajuste conta_corrente manualmente."
      );
    }
    if (compararMes(mesUltimo, alvo) < 0) {
      throw new ErroFechamento(
        "failed-precondition",
        "Fora de ordem: o último fechamento (versão anterior) foi feito " +
        `em ${formatarMes(mesUltimo)}; o próximo mês a fechar é ` +
        `${formatarMes(mesUltimo)}.`
      );
    }
    return;
  }

  const esperado = mesAnterior(mesNoFuso(e.agora, fuso));
  if (compararMes(alvo, esperado) !== 0) {
    throw new ErroFechamento(
      "failed-precondition",
      "Não há fechamentos anteriores: só é possível fechar o mês " +
      `imediatamente anterior ao atual (${formatarMes(esperado)}).`
    );
  }
}
