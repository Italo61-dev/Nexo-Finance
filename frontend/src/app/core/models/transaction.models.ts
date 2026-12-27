export type TransactionType = 'INCOME' | 'EXPENSE';
export type TransactionStatus = 'PENDING' | 'PAID' | 'CANCELED';
export type PaymentMethod = 'CASH' | 'PIX' | 'DEBIT_CARD' | 'CREDIT_CARD' | 'BOLETO' | 'TRANSFER' | 'OTHER';

/** Espelha TransactionResponseDTO da API. */
/** Resposta do estorno: o lançamento de estorno e os meses de planejamento em que os estornos entraram (#192). */
export type RefundResult = Transaction & { refundMonths?: string[] };

export interface Transaction {
  id: number;
  userId: number;
  type: TransactionType;
  description: string;
  amount: number;
  referenceDate: string;
  /** Mês em que o lançamento conta (AAAA-MM). Em compras no cartão, é o mês da fatura. */
  planningMonth: string;
  paymentDate: string | null;
  categoryId: number;
  categoryName: string;
  subcategoryId: number | null;
  subcategoryName: string | null;
  financialAccountId: number | null;
  financialAccountName: string | null;
  paymentMethod: PaymentMethod | null;
  status: TransactionStatus;
  createdAt: string;
  updatedAt: string;
  /** Compra que este lançamento estorna (#106); nulo quando não é estorno. */
  refundOfId?: number | null;
  /** Quanto desta compra já foi estornado. */
  refundedAmount?: number;
  /** Compra parcelada (#112): nulos quando é à vista. */
  installmentPurchaseId?: number | null;
  installmentNumber?: number | null;
  installmentCount?: number | null;
  installmentTotalAmount?: number | null;
  installmentPurchaseDate?: string | null;
  /** Estorno, ligado a uma compra ou avulso (#116). */
  refund?: boolean;
  /** Repetição que criou este lançamento (#125). */
  recurringTransactionId?: number | null;
  /** Posição escolhida dentro do dia (#160); nulo quando não foi reordenado. */
  dayPosition?: number | null;
  /** Gasto planejado no cartão (#187): conta no teto, fora da fatura e do limite até "Já comprei". */
  planned?: boolean;
  /** Planejado cujo mês acabou sem confirmação: saiu do teto ("Não feito"). */
  planReleased?: boolean;
}

/**
 * Ordem dentro de um mesmo dia (#160): primeiro os que a pessoa ainda não ordenou (os mais novos antes),
 * depois os ordenados, na posição escolhida.
 */
export function compareWithinDay(a: Transaction, b: Transaction): number {
  const pa = a.dayPosition ?? null;
  const pb = b.dayPosition ?? null;
  if (pa === null && pb === null) return b.id - a.id;
  if (pa === null) return -1;
  if (pb === null) return 1;
  return pa - pb || b.id - a.id;
}

/**
 * Alcance do estorno numa compra parcelada (#183): só a parcela, ela e as próximas, ou a compra inteira.
 * Fora da parcela única, cada parcela é estornada pelo que falta.
 */
export type RefundScope = 'INSTALLMENT' | 'REMAINING' | 'PURCHASE';

/** Estorno de compra no cartão: valor total ou parcial e a data. Valor nulo fora da parcela única. */
export interface RefundRequest {
  amount: number | null;
  refundDate: string;
  scope?: RefundScope;
}

/** Quanto ainda dá para estornar em cada alcance, e quantas parcelas ainda têm algo a estornar. */
export interface RefundOptions {
  installment: number;
  remaining: number;
  remainingCount: number;
  purchase: number;
  purchaseCount: number;
}

export function isRefund(transaction: Pick<Transaction, 'refundOfId' | 'refund'>): boolean {
  return !!transaction.refund || transaction.refundOfId != null;
}

/** Estorno lançado direto no cartão, sem compra ligada: pode ser editado. */
export function isStandaloneRefund(transaction: Pick<Transaction, 'refundOfId' | 'refund'>): boolean {
  return !!transaction.refund && transaction.refundOfId == null;
}

/** Valor com sinal para somar despesas: estorno desconta. */
export function expenseValue(transaction: Pick<Transaction, 'amount' | 'refundOfId' | 'refund'>): number {
  return isRefund(transaction) ? -Number(transaction.amount) : Number(transaction.amount);
}

/**
 * Quanto ainda dá para estornar da compra. Compra com data futura ainda não pode ser estornada; na parcelada,
 * vale a data da compra: a parcela de uma fatura futura pode (#183), e o estorno cai na fatura dela.
 */
export function refundableAmount(transaction: Transaction): number {
  if (isRefund(transaction)) return 0;
  const purchaseDate = transaction.installmentPurchaseId != null
    ? transaction.installmentPurchaseDate ?? transaction.referenceDate
    : transaction.referenceDate;
  if (purchaseDate > todayIso()) return 0;
  return Math.max(0, Math.round((Number(transaction.amount) - Number(transaction.refundedAmount ?? 0)) * 100) / 100);
}

/** "Estornada" (tudo) ou "Estorno parcial"; nulo se não teve estorno. */
export function refundLabel(transaction: Transaction): string | null {
  if (isRefund(transaction)) return 'Estorno';
  const refunded = Number(transaction.refundedAmount ?? 0);
  if (refunded <= 0) return null;
  return refundableAmount(transaction) <= 0 ? 'Estornada' : 'Estorno parcial';
}

type MonthChoice = Pick<Transaction, 'type' | 'paymentMethod' | 'installmentPurchaseId' | 'refund' | 'refundOfId'>;

/** A pessoa escolhe em que mês conta: entradas (#168) e contas a pagar (#178). No cartão, quem decide é a fatura. */
export function choosesPlanningMonth(transaction: MonthChoice): boolean {
  return transaction.type === 'INCOME'
    || (transaction.paymentMethod !== 'CREDIT_CARD' && transaction.installmentPurchaseId == null && !isRefund(transaction));
}

/** Conta num mês diferente do da data, por escolha da pessoa (#168, #178). */
export function countsInAnotherMonth(transaction: MonthChoice & Pick<Transaction, 'referenceDate' | 'planningMonth'>): boolean {
  return choosesPlanningMonth(transaction) && transaction.planningMonth !== transaction.referenceDate.slice(0, 7);
}

/** Dia do pagamento ao marcar como pago: a data do lançamento, ou hoje se ela ainda não chegou. */
export function paymentDateFor(referenceDate: string): string {
  const today = todayIso();
  return referenceDate > today ? today : referenceDate;
}

/** Espelha TransactionRequestDTO da API. */
export interface TransactionRequest {
  type: TransactionType;
  description: string;
  amount: number;
  referenceDate: string;
  paymentDate: string | null;
  categoryId: number;
  subcategoryId: number | null;
  financialAccountId: number | null;
  paymentMethod: PaymentMethod | null;
  status: TransactionStatus;
  /** Número de parcelas da compra no cartão; na compra parcelada, amount é o total. */
  installments?: number | null;
  /** Estorno avulso no cartão (#116). */
  refund?: boolean | null;
  /** Mês em que a entrada (#168) ou a conta a pagar (#178) conta. No cartão não vai: a API decide pela fatura. */
  planningMonth?: string | null;
  /** Gasto planejado no cartão (#187). */
  planned?: boolean | null;
}

/** "Já comprei" (#187): a data e o valor real do gasto planejado. */
export interface ConfirmPlannedRequest {
  referenceDate: string;
  amount: number;
}

/** Página do Spring Data. */
export interface Page<T> {
  content: T[];
  last: boolean;
  number: number;
  totalElements: number;
}

/** É parcela de uma compra em 2x ou mais. */
export function isInstallment(transaction: Pick<Transaction, 'installmentCount'>): boolean {
  return (transaction.installmentCount ?? 1) > 1;
}

/** "Parcela 2 de 3"; nulo quando é à vista. */
export function installmentLabel(transaction: Pick<Transaction, 'installmentNumber' | 'installmentCount'>): string | null {
  return isInstallment(transaction) ? `Parcela ${transaction.installmentNumber} de ${transaction.installmentCount}` : null;
}

/** Na compra parcelada, o pedido vale para a compra inteira: total, data da compra e número de parcelas. */
export function toTransactionRequest(transaction: Transaction, changes: Partial<TransactionRequest> = {}): TransactionRequest {
  const installment = transaction.installmentPurchaseId != null;
  return {
    type: transaction.type,
    description: transaction.description,
    amount: installment ? Number(transaction.installmentTotalAmount) : transaction.amount,
    referenceDate: installment ? transaction.installmentPurchaseDate! : transaction.referenceDate,
    installments: installment ? transaction.installmentCount : null,
    refund: isStandaloneRefund(transaction) || null,
    paymentDate: transaction.paymentDate,
    categoryId: transaction.categoryId,
    subcategoryId: transaction.subcategoryId,
    financialAccountId: transaction.financialAccountId,
    paymentMethod: transaction.paymentMethod,
    status: transaction.status,
    planned: transaction.planned || null,
    ...(choosesPlanningMonth(transaction) ? { planningMonth: transaction.planningMonth } : {}),
    ...changes
  };
}

function todayIso(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}
