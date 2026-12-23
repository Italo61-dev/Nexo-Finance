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
  /** Saldo de hoje (#126); nulo no cartão de crédito, que mostra limite. */
  balance?: number | null;
}

/** Espelha FinancialAccountRequestDTO da API. */
export interface FinancialAccountRequest {
  name: string;
  institution: string | null;
  type: AccountType;
  /** Saldo de hoje, só ao criar (#126). */
  currentBalance?: number | null;
}

export interface AccountTypeOption {
  value: AccountType;
  label: string;
  icon: string;
  /** Frase curta que ajuda a escolher o tipo. */
  description: string;
}

/** Rótulos e ícones de cada tipo de conta, na ordem exibida no formulário. */
export const ACCOUNT_TYPE_OPTIONS: readonly AccountTypeOption[] = [
  { value: 'CHECKING', label: 'Conta corrente', icon: 'account_balance', description: 'Salário, Pix e contas do dia a dia' },
  { value: 'SAVINGS', label: 'Poupança', icon: 'savings', description: 'Dinheiro guardado que rende' },
  { value: 'CREDIT_CARD', label: 'Cartão de crédito', icon: 'credit_card', description: 'Limite, fatura e datas de fechamento' },
  { value: 'WALLET', label: 'Dinheiro em espécie', icon: 'payments', description: 'Notas e moedas no bolso' },
  { value: 'INVESTMENT', label: 'Investimento', icon: 'show_chart', description: 'Corretora, CDB, Tesouro, ações' },
  { value: 'OTHER', label: 'Outro', icon: 'more_horiz', description: 'Vale-refeição ou qualquer outro lugar' }
];

export function accountTypeOption(type: AccountType): AccountTypeOption {
  return ACCOUNT_TYPE_OPTIONS.find(option => option.value === type) ?? ACCOUNT_TYPE_OPTIONS[ACCOUNT_TYPE_OPTIONS.length - 1];
}
