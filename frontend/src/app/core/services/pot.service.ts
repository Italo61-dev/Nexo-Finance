import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { FinancialAccount, PotCreateRequest, PotMovement, PotMovementRequest } from '../models/account.models';

/** Cofrinhos de uma conta (#177). Toda mudança devolve a conta com o saldo e os cofrinhos atualizados. */
@Injectable({ providedIn: 'root' })
export class PotService {
  private readonly http = inject(HttpClient);

  create(accountId: number, request: PotCreateRequest): Observable<FinancialAccount> {
    return this.http.post<FinancialAccount>(this.url(accountId), request);
  }

  rename(accountId: number, potId: number, name: string): Observable<FinancialAccount> {
    return this.http.put<FinancialAccount>(`${this.url(accountId)}/${potId}`, { name });
  }

  /** O dinheiro volta para o disponível da conta. */
  delete(accountId: number, potId: number): Observable<FinancialAccount> {
    return this.http.delete<FinancialAccount>(`${this.url(accountId)}/${potId}`);
  }

  move(accountId: number, potId: number, request: PotMovementRequest): Observable<FinancialAccount> {
    return this.http.post<FinancialAccount>(`${this.url(accountId)}/${potId}/movements`, request);
  }

  getMovements(accountId: number, potId: number): Observable<PotMovement[]> {
    return this.http.get<PotMovement[]>(`${this.url(accountId)}/${potId}/movements`);
  }

  private url(accountId: number): string {
    return `/api/v1/accounts/${accountId}/pots`;
  }
}
