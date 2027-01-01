/**
 * Cálculo do fechamento mensal, em funções puras (sem Firestore), para
 * poder ser testado isoladamente. O acesso ao banco fica em index.ts.
 *
 * CONVENÇÃO DO SALDO
 * conta_corrente.saldo é o valor disponível para o mês em aberto, já com a
 * meta desse mês incluída (é assim que o painel do app compara totalGasto
 * com saldoDisponivel). Portanto, fechar o mês M significa:
 *
 *   saldoFinal = saldoInicial(M) - gasto(M) + creditoReceitas(M)
 *                + metaCreditada
 *
 * metaCreditada é a meta vigente em M+1 (veja metaVigente) e se refere ao
 * mês M+1. creditoReceitas(M) é a soma de valorTributos das receitas de M
 * cuja classificacaoTributosId é a classificação (a provisão de tributos),
 * mais os ressarcimentos de M lançados na classificação (tipo
 * "ressarcivel": gasto feito por outra pessoa e devolvido depois).
 * O saldoFinal de M é o saldoInicial de M+1.
 *
 * Durante o mês, o disponível no app é conta_corrente.saldo mais o
 * creditoReceitas do mês em aberto, ainda não incorporado ao saldo.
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
  /** Lista de {aPartirDe: "AAAA-MM", valor}; ausente = sem ajustes. */
  ajustesMeta?: unknown;
}

/** Receita como lida do Firestore (só os campos usados no fechamento). */
export interface ReceitaFechamento {
  id: string;
  data: unknown;
  valorTributos: unknown;
  classificacaoTributosId: unknown;
}

export interface CreditosReceitas {
  /** Soma de valorTributos por classificacaoTributosId. */
  porClassificacao: Map<string, number>;
  avisos: string[];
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
  /** Ausente nos registros antigos, que valem 0. */
  creditoReceitas: number;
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
  /**
   * Crédito das receitas de M por classificação (somarCreditosReceitas).
   * Ausente = nenhum crédito.
   */
  creditosReceitas?: Map<string, number>;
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

/**
 * Valida os campos de um documento de "fechamentos". O creditoReceitas
 * ausente (registros anteriores às receitas) vale 0.
 * @param {string} id - Id do documento, para a mensagem de erro
 * @param {Record<string, unknown>} d - Dados do documento
 * @return {RegistroFechamento} Registro validado
 */
export function lerRegistroFechamento(
  id: string,
  d: Record<string, unknown>
): RegistroFechamento {
  const numero = (campo: string, padrao?: number): number => {
    const valor = d[campo] ?? padrao;
    if (!ehNumero(valor)) {
      throw new ErroFechamento(
        "failed-precondition",
        `Registro fechamentos/${id} com o campo '${campo}' inválido. ` +
        "Corrija o documento antes de reprocessar."
      );
    }
    return valor;
  };

  const registro: RegistroFechamento = {
    classificacaoId: String(d.classificacaoId ?? ""),
    ano: numero("ano"),
    mes: numero("mes"),
    saldoInicial: numero("saldoInicial"),
    gasto: numero("gasto"),
    metaCreditada: numero("metaCreditada"),
    creditoReceitas: numero("creditoReceitas", 0),
    saldoFinal: numero("saldoFinal"),
    fechadoEm: numero("fechadoEm"),
  };
  if (ehNumero(d.reprocessadoEm)) {
    registro.reprocessadoEm = d.reprocessadoEm;
  }
  return registro;
}

// ---------------------------------------------------------------------
// Meta vigente
// ---------------------------------------------------------------------

const FORMATO_MES = /^(\d{4})-(0[1-9]|1[0-2])$/;

/**
 * Lê um mês no formato "AAAA-MM".
 * @param {unknown} texto - Valor lido do Firestore
 * @return {MesAno | null} Mês, ou null se o formato for inválido
 */
export function lerMes(texto: unknown): MesAno | null {
  if (typeof texto !== "string") return null;
  const m = FORMATO_MES.exec(texto.trim());
  return m ? {ano: Number(m[1]), mes: Number(m[2])} : null;
}

/**
 * Meta que vale em um mês: o valor do ajuste com o maior aPartirDe menor
 * ou igual ao mês; sem ajuste aplicável, a metaMensal. Ajustes com mês ou
 * valor inválido são ignorados. Mesma regra de MetaVigente.kt no app.
 * @param {unknown} metaMensal - classificacoes.metaMensal
 * @param {unknown} ajustesMeta - classificacoes.ajustesMeta
 * @param {MesAno} mes - Mês de referência
 * @return {unknown} Valor da meta (pode ser inválido, se metaMensal for)
 */
export function metaVigente(
  metaMensal: unknown,
  ajustesMeta: unknown,
  mes: MesAno
): unknown {
  if (!Array.isArray(ajustesMeta)) return metaMensal;

  let escolhido: {mes: MesAno; valor: number} | null = null;
  for (const ajuste of ajustesMeta) {
    const inicio = lerMes(ajuste?.aPartirDe);
    const valor = ajuste?.valor;
    if (!inicio || !ehNumero(valor) || valor < 0) continue;
    if (compararMes(inicio, mes) > 0) continue;
    if (!escolhido || compararMes(inicio, escolhido.mes) >= 0) {
      escolhido = {mes: inicio, valor};
    }
  }
  return escolhido ? escolhido.valor : metaMensal;
}

/**
 * Soma, por classificação de tributos, o valorTributos das receitas cuja
 * data cai no mês civil informado (no fuso de Brasília).
 * @param {ReceitaFechamento[]} receitas - Receitas de um intervalo que
 *   contém o mês (as de fora são ignoradas)
 * @param {MesAno} mes - Mês do fechamento
 * @param {string} fuso - Fuso IANA
 * @return {CreditosReceitas} Créditos por classificação e avisos
 */
export function somarCreditosReceitas(
  receitas: ReceitaFechamento[],
  mes: MesAno,
  fuso: string = FUSO_PADRAO
): CreditosReceitas {
  const porClassificacao = new Map<string, number>();
  const avisos: string[] = [];

  for (const receita of receitas) {
    if (!ehNumero(receita.data)) {
      avisos.push(`Receita ${receita.id} sem data válida: ignorada.`);
      continue;
    }
    if (compararMes(mesNoFuso(receita.data, fuso), mes) !== 0) continue;

    const id = receita.classificacaoTributosId;
    const valor = receita.valorTributos;
    if (typeof id !== "string" || id === "") {
      if (ehNumero(valor) && valor !== 0) {
        avisos.push(
          `Receita ${receita.id} com tributos e sem ` +
          "classificacaoTributosId: crédito ignorado."
        );
      }
      continue;
    }
    if (!ehNumero(valor)) {
      avisos.push(
        `Receita ${receita.id} com valorTributos inválido: contada como 0.`
      );
      continue;
    }
    porClassificacao.set(id, (porClassificacao.get(id) ?? 0) + valor);
  }

  for (const [id, total] of porClassificacao) {
    porClassificacao.set(id, arredondar(total));
  }
  return {porClassificacao, avisos};
}

/** Ressarcimento como lido do Firestore (coleção "ressarcimentos"). */
export interface RessarcimentoFechamento {
  id: string;
  data: unknown;
  valor: unknown;
  classificacaoId: unknown;
}

/**
 * Soma, por classificação, o valor dos ressarcimentos cuja data cai no
 * mês civil informado (no fuso de Brasília). O ressarcimento devolve à
 * classificação o que foi gasto em nome de outra pessoa; ele entra no
 * fechamento junto com o crédito das receitas (campo creditoReceitas).
 * @param {RessarcimentoFechamento[]} ressarcimentos - Ressarcimentos de um
 *   intervalo que contém o mês (os de fora são ignorados)
 * @param {MesAno} mes - Mês do fechamento
 * @param {string} fuso - Fuso IANA
 * @return {CreditosReceitas} Créditos por classificação e avisos
 */
export function somarRessarcimentos(
  ressarcimentos: RessarcimentoFechamento[],
  mes: MesAno,
  fuso: string = FUSO_PADRAO
): CreditosReceitas {
  const r = somarCreditosReceitas(
    ressarcimentos.map((x) => ({
      id: x.id,
      data: x.data,
      valorTributos: x.valor,
      classificacaoTributosId: x.classificacaoId,
    })),
    mes,
    fuso
  );
  return {
    porClassificacao: r.porClassificacao,
    avisos: r.avisos.map((a) => a
      .replace(/^Receita /, "Ressarcimento ")
      .replace("com tributos e sem classificacaoTributosId",
        "sem classificacaoId")
      .replace("valorTributos inválido", "valor inválido")),
  };
}

/**
 * Soma dois mapas de crédito por classificação, arredondando em centavos.
 * @param {Map<string, number>} a - Primeiro mapa
 * @param {Map<string, number>} b - Segundo mapa
 * @return {Map<string, number>} Soma por classificação
 */
export function somarCreditos(
  a: Map<string, number>,
  b: Map<string, number>
): Map<string, number> {
  const total = new Map(a);
  for (const [id, valor] of b) {
    total.set(id, arredondar((total.get(id) ?? 0) + valor));
  }
  return total;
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
    return calcularPeriodoCiclo(ano, mes, diaInicioCiclo, diaInicioCiclo);
  }

  return {inicio: inicioDate.getTime(), fim: fimDate.getTime()};
}

/**
 * @param {number} ano - Ano
 * @param {number} mes - Mês (1..12)
 * @return {number} Quantidade de dias do mês
 */
export function diasNoMes(ano: number, mes: number): number {
  return new Date(Date.UTC(ano, mes, 0)).getUTCDate();
}

/**
 * Dia [dia] no mês, limitado ao último dia: 29, 30 e 31 viram o último
 * dia nos meses mais curtos, em vez de transbordar para o mês seguinte.
 * @param {number} ano - Ano
 * @param {number} mes - Mês (1..12)
 * @param {number} dia - Dia desejado
 * @return {number} Dia válido no mês
 */
export function diaNoMes(ano: number, mes: number, dia: number): number {
  return Math.min(Math.max(1, dia), diasNoMes(ano, mes));
}

/** Documento de "ciclosFonte" já lido. */
export interface CicloRegistrado {
  ano: number;
  mes: number;
  diaInicioCiclo: number;
}

/**
 * Dia de ciclo que vale em um mês, calculado sem gravar: o documento do
 * próprio mês; sem ele, o último documento anterior (mesmo que vários
 * meses antes); sem nenhum, o dia atual da fonte. Mesma regra de
 * CiclosCartao.diaVigente no app.
 * @param {CicloRegistrado[]} historico - Documentos da fonte
 * @param {number} diaFonte - fontes.diaInicioCiclo
 * @param {MesAno} mes - Mês de referência
 * @return {number} Dia vigente
 */
export function diaCicloVigente(
  historico: CicloRegistrado[],
  diaFonte: number,
  mes: MesAno
): number {
  let escolhido: CicloRegistrado | null = null;
  for (const c of historico) {
    if (compararMes(c, mes) > 0) continue;
    if (!escolhido || compararMes(c, escolhido) > 0) escolhido = c;
  }
  return escolhido ? escolhido.diaInicioCiclo : diaFonte;
}

/**
 * Período de um ciclo de cartão a partir dos dias do histórico: o dia do
 * PRÓPRIO mês fecha o ciclo e o dia do mês ANTERIOR abre. Dias 29 a 31
 * viram o último dia do mês nos meses mais curtos.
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
  const anterior = mesAnterior({ano, mes});

  const fimDate = new Date();
  fimDate.setFullYear(ano, mes - 1, diaNoMes(ano, mes, diaFim));
  fimDate.setHours(0, 0, 0, 0);

  const inicioDate = new Date();
  inicioDate.setFullYear(
    anterior.ano, anterior.mes - 1,
    diaNoMes(anterior.ano, anterior.mes, diaInicio)
  );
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

  const creditos = e.creditosReceitas ?? new Map<string, number>();
  for (const [id, valor] of creditos) {
    if (!idsClassificacoes.has(id) && valor !== 0) {
      avisos.push(
        `Crédito de receitas de R$ ${valor} para a classificação ${id}, ` +
        "que não existe: não entra em nenhum saldo."
      );
    }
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
    const creditoReceitas = arredondar(
      e.creditosReceitas?.get(id) ?? 0
    );
    const saldoFinal = arredondar(
      atual.saldoInicial - gasto + creditoReceitas + atual.metaCreditada
    );
    const delta = arredondar(saldoFinal - atual.saldoFinal);

    registros.push({
      ...atual, gasto, creditoReceitas, saldoFinal, reprocessadoEm: e.agora,
    });

    detalhes.push(
      `Classificação ${id}: gasto ${atual.gasto} -> ${gasto} | ` +
      `crédito de receitas ${atual.creditoReceitas} -> ${creditoReceitas} | ` +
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

  const seguinte = mesSeguinte(alvo);

  for (const classificacao of e.classificacoes) {
    const id = classificacao.id;

    // A meta creditada agora é a que vale no mês que começa (M+1).
    const meta = metaValida(
      metaVigente(classificacao.metaMensal, classificacao.ajustesMeta,
        seguinte),
      id, avisos
    );

    const saldoConta = e.contas.get(id)?.saldo;
    let saldoInicial: number;
    if (ehNumero(saldoConta)) {
      saldoInicial = saldoConta;
    } else {
      // Sem saldo, assume que M começou só com a meta que valia em M.
      saldoInicial = metaValida(
        metaVigente(classificacao.metaMensal, classificacao.ajustesMeta,
          alvo),
        id, []
      );
      avisos.push(
        `Classificação ${id} sem saldo em conta_corrente: ` +
        `usando a meta de ${formatarMes(alvo)} (${saldoInicial}) ` +
        "como saldo inicial."
      );
    }

    const gasto = arredondar(e.gastos.porClassificacao.get(id)?.total ?? 0);
    const creditoReceitas = arredondar(
      e.creditosReceitas?.get(id) ?? 0
    );
    const saldoFinal = arredondar(
      saldoInicial - gasto + creditoReceitas + meta
    );

    registros.push({
      classificacaoId: id,
      ano: alvo.ano,
      mes: alvo.mes,
      saldoInicial,
      gasto,
      metaCreditada: meta,
      creditoReceitas,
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
      `gasto=${gasto} | crédito de receitas=${creditoReceitas} | ` +
      `meta creditada=${meta} | saldo final=${saldoFinal}`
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
 * Valida a meta: ausente, não numérica ou negativa vale 0, com aviso.
 * @param {unknown} meta - Meta vigente lida
 * @param {string} id - Classificação, para a mensagem
 * @param {string[]} avisos - Lista que recebe o aviso
 * @return {number} Meta a usar
 */
function metaValida(meta: unknown, id: string, avisos: string[]): number {
  if (ehNumero(meta) && meta >= 0) return meta;
  avisos.push(
    `Classificação ${id} com metaMensal ausente ou inválida ` +
    `(${String(meta)}): usando 0.`
  );
  return 0;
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
