export type AccountType = 'CHECKING' | 'SAVINGS' | 'CREDIT_CARD' | 'WALLET' | 'INVESTMENT' | 'OTHER';

/** Espelha FinancialAccountResponseDTO da API. */
export interface FinancialAccount {
  id: number;
  userId: number;
  name: string;
  institution: string | null;
  type: AccountType;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

/** Espelha FinancialAccountRequestDTO da API. */
export interface FinancialAccountRequest {
  name: string;
  institution: string | null;
  type: AccountType;
}

export interface AccountTypeOption {
  value: AccountType;
  label: string;
  icon: string;
}

/** Rótulos e ícones de cada tipo de conta, na ordem exibida no formulário. */
export const ACCOUNT_TYPE_OPTIONS: readonly AccountTypeOption[] = [
  { value: 'CHECKING', label: 'Conta corrente', icon: 'account_balance' },
  { value: 'SAVINGS', label: 'Poupança', icon: 'savings' },
  { value: 'CREDIT_CARD', label: 'Cartão de crédito', icon: 'credit_card' },
  { value: 'WALLET', label: 'Carteira', icon: 'account_balance_wallet' },
  { value: 'INVESTMENT', label: 'Investimento', icon: 'show_chart' },
  { value: 'OTHER', label: 'Outro', icon: 'more_horiz' }
];

export function accountTypeOption(type: AccountType): AccountTypeOption {
  return ACCOUNT_TYPE_OPTIONS.find(option => option.value === type) ?? ACCOUNT_TYPE_OPTIONS[ACCOUNT_TYPE_OPTIONS.length - 1];
}
