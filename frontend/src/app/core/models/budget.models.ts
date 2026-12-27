/** Padrão do sistema para "Avisar quando chegar em" quando o perfil não define um. */
export const DEFAULT_ALERT_PERCENTAGE = 80;

/** Faixas do teto, da mais leve para a mais grave. */
export type AlertStatus = 'NORMAL' | 'WARNING' | 'LIMIT_REACHED' | 'EXCEEDED';

export const ALERT_SEVERITY: Record<AlertStatus, number> = { NORMAL: 0, WARNING: 1, LIMIT_REACHED: 2, EXCEEDED: 3 };

export const ALERT_LABEL: Record<AlertStatus, string> = {
  NORMAL: 'No controle',
  WARNING: 'Atenção',
  LIMIT_REACHED: 'No limite',
  EXCEEDED: 'Estourado'
};

/** Espelha AlertResponseDTO da API. */
export interface BudgetAlert {
  id: number;
  userId: number;
  categoryId: number;
  categoryName: string;
  referenceMonth: string;
  alertStatus: AlertStatus;
  spentAmount: number;
  reachedPercentage: number;
  notifiedAt: string | null;
  read: boolean;
  createdAt: string;
  updatedAt: string;
}

/** Espelha BudgetResponseDTO da API. */
export interface Budget {
  id: number;
  userId: number;
  categoryId: number;
  categoryName: string;
  referenceMonth: string;
  limitAmount: number;
  /** Percentual efetivo: o do teto ou, se vazio, o padrão do perfil. */
  alertPercentage: number;
  inheritedAlertPercentage: boolean;
  createdAt: string;
  updatedAt: string;
}

/** Espelha BudgetDetailResponseDTO da API. */
export interface BudgetDetail {
  budget: Budget;
  spentAmount: number;
  remainingAmount: number;
  reachedPercentage: number;
  alertStatus: AlertStatus;
  alert: BudgetAlert | null;
  /** Parte de spentAmount que ainda é gasto planejado no cartão (#187). */
  plannedAmount?: number;
}

/** Espelha MonthlyPlanningSummaryResponseDTO da API. */
export interface MonthlyPlanningSummary {
  planningMonth: string;
  totalIncome: number;
  totalExpenses: number;
  globalBalance: number;
  totalBudgetLimit: number;
  totalBudgetCommitted: number;
  totalBudgetRemaining: number;
  activeAlertCount: number;
  unreadAlertCount: number;
  categories: BudgetDetail[];
}

export interface BudgetRequest {
  categoryId: number;
  referenceMonth: string;
  limitAmount: number;
  /** Vazio: usa o padrão do perfil. */
  alertPercentage: number | null;
}

export interface BudgetUpdateRequest {
  limitAmount: number;
  alertPercentage: number | null;
}

/** O que já está comprometido num mês futuro de planejamento (#86). */
export interface CommitmentMonth {
  planningMonth: string;
  totalAmount: number;
  /** Parcelas de compras parceladas que caem neste mês. */
  installmentCount: number;
  /** Lançamentos (sem contar estornos) que caem neste mês. */
  itemCount: number;
  categories: { categoryId: number | null; categoryName: string | null; amount: number }[];
}
