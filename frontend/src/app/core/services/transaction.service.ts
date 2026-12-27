import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { EMPTY, Observable, expand, map, reduce } from 'rxjs';
import { Page, Transaction, TransactionRequest, RefundRequest, RefundOptions, RefundResult, ConfirmPlannedRequest } from '../models/transaction.models';

const PAGE_SIZE = 100;

@Injectable({
  providedIn: 'root'
})
export class TransactionService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/v1/transactions';

  /** Todos os lançamentos de um mês de planejamento (AAAA-MM), buscando todas as páginas. */
  getMonth(month: string): Observable<Transaction[]> {
    const page = (number: number) => {
      const params = new HttpParams()
        .set('month', month)
        .set('page', number)
        .set('size', PAGE_SIZE)
        .set('sort', 'referenceDate,desc');
      return this.http.get<Page<Transaction>>(this.url, { params });
    };
    return page(0).pipe(
      expand(result => (result.last ? EMPTY : page(result.number + 1))),
      map(result => result.content),
      reduce((all, items) => all.concat(items), [] as Transaction[])
    );
  }

  create(request: TransactionRequest): Observable<Transaction> {
    return this.http.post<Transaction>(this.url, request);
  }

  update(id: number, request: TransactionRequest): Observable<Transaction> {
    return this.http.put<Transaction>(`${this.url}/${id}`, request);
  }

  /** Quanto ainda dá para estornar só desta parcela, dela em diante e da compra inteira (#183). */
  refundOptions(id: number): Observable<RefundOptions> {
    return this.http.get<RefundOptions>(`${this.url}/${id}/refunds/options`);
  }

  /** Registra o estorno de uma compra no cartão (#106); na parcelada, com o alcance escolhido (#183). */
  refund(id: number, request: RefundRequest): Observable<RefundResult> {
    return this.http.post<RefundResult>(`${this.url}/${id}/refunds`, request);
  }

  /** Guarda a nova ordem dos lançamentos de um dia (#160): o primeiro id fica em cima. */
  reorderDay(referenceDate: string, transactionIds: number[]): Observable<void> {
    return this.http.put<void>(`${this.url}/day-order`, { referenceDate, transactionIds });
  }

  /** Cancela o lançamento: ele deixa de contar nos totais e nos tetos. */
  /** "Já comprei" (#187): o planejado vira compra de verdade, na fatura da data real. */
  confirmPlanned(id: number, request: ConfirmPlannedRequest): Observable<Transaction> {
    return this.http.post<Transaction>(`${this.url}/${id}/confirm`, request);
  }

  /** Planejados para a pergunta "Você fez esse gasto?" do fim do mês (#187). */
  plannedToAsk(): Observable<Transaction[]> {
    return this.http.get<Transaction[]>(`${this.url}/planned/ask`);
  }

  cancel(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }
}
