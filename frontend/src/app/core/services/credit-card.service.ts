import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { BillingCycle, CardSettingsPreview, Invoice, InvoiceDetail, InvoicePaymentRequest, CreditCard, CreditCardRequest } from '../models/credit-card.models';

@Injectable({
  providedIn: 'root'
})
export class CreditCardService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/v1/credit-cards';

  getCards(options: { includeArchived?: boolean } = {}): Observable<CreditCard[]> {
    let params = new HttpParams();
    if (options.includeArchived) params = params.set('includeArchived', 'true');
    return this.http.get<CreditCard[]>(this.url, { params });
  }

  /** `accountId` é o id da conta do cartão. */
  getCard(accountId: number): Observable<CreditCard> {
    return this.http.get<CreditCard>(`${this.url}/${accountId}`);
  }

  /** Fatura em que entra uma compra feita na data (AAAA-MM-DD) com este cartão. */
  getCycleForPurchase(accountId: number, date: string): Observable<BillingCycle> {
    return this.http.get<BillingCycle>(`${this.url}/${accountId}/cycle`, { params: new HttpParams().set('date', date) });
  }

  /** Cria a conta do tipo cartão e os dados do cartão juntos. */
  createCard(request: CreditCardRequest): Observable<CreditCard> {
    return this.http.post<CreditCard>(this.url, request);
  }

  /** Atualiza o cartão; também completa uma conta de cartão que ainda não tem esses dados. */
  updateCard(accountId: number, request: CreditCardRequest): Observable<CreditCard> {
    return this.http.put<CreditCard>(`${this.url}/${accountId}`, request);
  }

  getCycles(accountId: number, count = 3): Observable<BillingCycle[]> {
    return this.http.get<BillingCycle[]>(`${this.url}/${accountId}/cycles`, { params: { count } });
  }

  /** Próximas faturas para uma configuração ainda não salva (etapa do ciclo). */
  previewCycles(dueDay: number, closingDaysBeforeDue: number, count = 3): Observable<BillingCycle[]> {
    return this.http.get<BillingCycle[]>(`${this.url}/cycles/preview`, { params: { dueDay, closingDaysBeforeDue, count } });
  }

  /** Como as faturas de um cartão já salvo ficam com outro vencimento ou fechamento, antes de salvar (#184). */
  previewSettings(accountId: number, dueDay: number, closingDaysBeforeDue: number, count = 3): Observable<CardSettingsPreview> {
    return this.http.get<CardSettingsPreview>(`${this.url}/${accountId}/cycles/preview`, { params: { dueDay, closingDaysBeforeDue, count } });
  }

  /** Faturas recentes, a aberta e as duas próximas, da mais antiga para a mais nova. */
  getInvoices(accountId: number): Observable<Invoice[]> {
    return this.http.get<Invoice[]>(`${this.url}/${accountId}/invoices`);
  }

  getInvoice(accountId: number, dueMonth: string): Observable<InvoiceDetail> {
    return this.http.get<InvoiceDetail>(`${this.url}/${accountId}/invoices/${dueMonth}`);
  }

  /** Pagamento integral, parcial ou antecipado. Não vira lançamento: não mexe em teto nem em saldo. */
  payInvoice(accountId: number, dueMonth: string, request: InvoicePaymentRequest): Observable<InvoiceDetail> {
    return this.http.post<InvoiceDetail>(`${this.url}/${accountId}/invoices/${dueMonth}/payments`, request);
  }

  deletePayment(accountId: number, paymentId: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${accountId}/invoices/payments/${paymentId}`);
  }
}
