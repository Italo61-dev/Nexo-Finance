import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { RecurringTransaction, RecurringTransactionRequest } from '../models/recurring-transaction.models';

@Injectable({ providedIn: 'root' })
export class RecurringTransactionService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/v1/recurring-transactions';

  list(): Observable<RecurringTransaction[]> {
    return this.http.get<RecurringTransaction[]>(this.url);
  }

  create(request: RecurringTransactionRequest): Observable<RecurringTransaction> {
    return this.http.post<RecurringTransaction>(this.url, request);
  }

  update(id: number, request: RecurringTransactionRequest): Observable<RecurringTransaction> {
    return this.http.put<RecurringTransaction>(`${this.url}/${id}`, request);
  }

  /** Encerra a repetição: as próximas ocorrências a pagar são excluídas. */
  end(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }
}
