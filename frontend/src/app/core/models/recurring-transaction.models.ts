import { PaymentMethod, TransactionType } from './transaction.models';

/** Lançamento que se repete todo mês (#125). */
export interface RecurringTransaction {
  id: number;
  type: TransactionType;
  description: string;
  amount: number;
  categoryId: number;
  categoryName: string;
  subcategoryId: number | null;
  subcategoryName: string | null;
  financialAccountId: number | null;
  financialAccountName: string | null;
  paymentMethod: PaymentMethod | null;
  dayOfMonth: number;
  startMonth: string;
  endMonth: string | null;
  /** Próxima data em que acontece; nulo se já terminou. */
  nextDate: string | null;
  /** Conta no mês anterior ao da data (#168): o salário de janeiro paga dezembro. */
  countsForPreviousMonth?: boolean;
  /** Cada mês vira um gasto planejado no cartão (#187). */
  planned?: boolean;
}

export interface RecurringTransactionRequest {
  type: TransactionType;
  description: string;
  amount: number;
  categoryId: number;
  subcategoryId: number | null;
  financialAccountId: number | null;
  paymentMethod: PaymentMethod | null;
  dayOfMonth: number;
  startMonth?: string | null;
  endMonth?: string | null;
  countsForPreviousMonth?: boolean;
  planned?: boolean;
}

/** Resultado do formulário quando salva uma repetição em vez de um lançamento. */
export interface RecurringSaved {
  recurring: RecurringTransaction;
}

export function isRecurringSaved(value: unknown): value is RecurringSaved {
  return !!value && typeof value === 'object' && 'recurring' in value;
}
