/** Aviso de vencimento do sino (#129). */
export type DueAlertKind = 'INVOICE' | 'BILL';
export type DueAlertStage = 'SOON' | 'OVERDUE';

export interface DueAlert {
  kind: DueAlertKind;
  referenceId: number;
  title: string;
  amount: number;
  dueDate: string;
  /** Negativo quando já venceu. */
  daysUntilDue: number;
  stage: DueAlertStage;
  read: boolean;
  /** Fatura: o cartão e a fatura (AAAA-MM do vencimento). */
  accountId: number | null;
  dueMonth: string | null;
  /** Conta a pagar: mês dela nos lançamentos. */
  planningMonth: string | null;
}

/** "vence hoje", "vence amanhã", "vence em 3 dias", "venceu ontem", "venceu há 5 dias". */
export function dueWhen(days: number): string {
  if (days === 0) return 'vence hoje';
  if (days === 1) return 'vence amanhã';
  if (days > 1) return `vence em ${days} dias`;
  if (days === -1) return 'venceu ontem';
  return `venceu há ${-days} dias`;
}

export function dueAlertKey(alert: Pick<DueAlert, 'kind' | 'referenceId' | 'dueDate'>): string {
  return `${alert.kind}:${alert.referenceId}:${alert.dueDate}`;
}
