import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { FinancialAccount, FinancialAccountRequest } from '../models/account.models';

@Injectable({
  providedIn: 'root'
})
export class AccountService {
  private readonly http = inject(HttpClient);
  private readonly accountsUrl = '/api/v1/accounts';

  /** Contas ativas do usuário; com `includeArchived`, traz também as arquivadas. */
  getAccounts(options: { includeArchived?: boolean } = {}): Observable<FinancialAccount[]> {
    let params = new HttpParams();
    if (options.includeArchived) params = params.set('includeInactive', 'true');
    return this.http.get<FinancialAccount[]>(this.accountsUrl, { params });
  }

  createAccount(request: FinancialAccountRequest): Observable<FinancialAccount> {
    return this.http.post<FinancialAccount>(this.accountsUrl, request);
  }

  updateAccount(id: number, request: FinancialAccountRequest): Observable<FinancialAccount> {
    return this.http.put<FinancialAccount>(`${this.accountsUrl}/${id}`, request);
  }

  /** Ajustar saldo (#126): informa quanto há na conta hoje. */
  adjustBalance(id: number, currentBalance: number): Observable<FinancialAccount> {
    return this.http.put<FinancialAccount>(`${this.accountsUrl}/${id}/balance`, { currentBalance });
  }

  /** Arquiva (desativação lógica): o histórico é preservado. */
  archiveAccount(id: number): Observable<void> {
    return this.http.delete<void>(`${this.accountsUrl}/${id}`);
  }

  restoreAccount(id: number): Observable<FinancialAccount> {
    return this.http.put<FinancialAccount>(`${this.accountsUrl}/${id}/reactivate`, {});
  }

  /** Exclui de vez; a API recusa (409) se a conta já foi usada em lançamentos. */
  deleteAccountPermanently(id: number): Observable<void> {
    return this.http.delete<void>(`${this.accountsUrl}/${id}/permanent`);
  }
}
