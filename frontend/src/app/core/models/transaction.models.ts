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
