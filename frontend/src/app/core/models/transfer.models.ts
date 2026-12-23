/** Transferência entre contas (#127): só move saldo; não é gasto nem receita. */
export interface AccountTransfer {
  id: number;
  fromAccountId: number;
  fromAccountName: string;
  toAccountId: number;
  toAccountName: string;
  amount: number;
  transferDate: string;
  description: string | null;
}

export interface AccountTransferRequest {
  fromAccountId: number;
  toAccountId: number;
  amount: number;
  transferDate: string;
  description: string | null;
}
