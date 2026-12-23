import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AccountTransfer, AccountTransferRequest } from '../models/transfer.models';

@Injectable({ providedIn: 'root' })
export class TransferService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/v1/transfers';

  /** Transferências de um mês (AAAA-MM), pela data. */
  getMonth(month: string): Observable<AccountTransfer[]> {
    return this.http.get<AccountTransfer[]>(this.url, { params: new HttpParams().set('month', month) });
  }

  create(request: AccountTransferRequest): Observable<AccountTransfer> {
    return this.http.post<AccountTransfer>(this.url, request);
  }

  update(id: number, request: AccountTransferRequest): Observable<AccountTransfer> {
    return this.http.put<AccountTransfer>(`${this.url}/${id}`, request);
  }

  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }
}
