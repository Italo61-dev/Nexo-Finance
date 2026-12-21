export type TransactionType = 'INCOME' | 'EXPENSE';
export type TransactionStatus = 'PENDING' | 'PAID' | 'CANCELED';
export type PaymentMethod = 'CASH' | 'PIX' | 'DEBIT_CARD' | 'CREDIT_CARD' | 'BOLETO' | 'TRANSFER' | 'OTHER';

/** Espelha TransactionResponseDTO da API. */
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
}

/** Estorno de compra no cartão: valor total ou parcial e a data. */
export interface RefundRequest {
  amount: number;
  refundDate: string;
}

export function isRefund(transaction: Pick<Transaction, 'refundOfId'>): boolean {
  return transaction.refundOfId != null;
}

/** Valor com sinal para somar despesas: estorno desconta. */
export function expenseValue(transaction: Pick<Transaction, 'amount' | 'refundOfId'>): number {
  return isRefund(transaction) ? -Number(transaction.amount) : Number(transaction.amount);
}

/** Quanto ainda dá para estornar da compra. */
export function refundableAmount(transaction: Transaction): number {
  if (isRefund(transaction)) return 0;
  return Math.max(0, Math.round((Number(transaction.amount) - Number(transaction.refundedAmount ?? 0)) * 100) / 100);
}

/** "Estornada" (tudo) ou "Estorno parcial"; nulo se não teve estorno. */
export function refundLabel(transaction: Transaction): string | null {
  if (isRefund(transaction)) return 'Estorno';
  const refunded = Number(transaction.refundedAmount ?? 0);
  if (refunded <= 0) return null;
  return refundableAmount(transaction) <= 0 ? 'Estornada' : 'Estorno parcial';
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
}

/** Página do Spring Data. */
export interface Page<T> {
  content: T[];
  last: boolean;
  number: number;
  totalElements: number;
}

export function toTransactionRequest(transaction: Transaction, changes: Partial<TransactionRequest> = {}): TransactionRequest {
  return {
    type: transaction.type,
    description: transaction.description,
    amount: transaction.amount,
    referenceDate: transaction.referenceDate,
    paymentDate: transaction.paymentDate,
    categoryId: transaction.categoryId,
    subcategoryId: transaction.subcategoryId,
    financialAccountId: transaction.financialAccountId,
    paymentMethod: transaction.paymentMethod,
    status: transaction.status,
    ...changes
  };
}
