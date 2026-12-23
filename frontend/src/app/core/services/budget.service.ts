import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, catchError, map, of } from 'rxjs';
import {
  BudgetAlert,
  BudgetDetail,
  BudgetRequest,
  BudgetUpdateRequest,
  DEFAULT_ALERT_PERCENTAGE,
  MonthlyPlanningSummary, CommitmentMonth } from '../models/budget.models';


@Injectable({
  providedIn: 'root'
})
export class BudgetService {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/v1/budgets';

  /** Tetos de um mês (AAAA-MM) com gasto, quanto falta e faixa de alerta. */
  /** Compromissos dos próximos meses: parcelas, compras depois do fechamento e contas lançadas para frente. */
  getCommitments(months = 24): Observable<CommitmentMonth[]> {
    return this.http.get<CommitmentMonth[]>(`${this.url}/commitments`, { params: new HttpParams().set('months', months) });
  }

  getSummary(month: string): Observable<MonthlyPlanningSummary> {
    return this.http.get<MonthlyPlanningSummary>(`${this.url}/summary`, { params: new HttpParams().set('month', month) });
  }

  create(request: BudgetRequest): Observable<BudgetDetail> {
    return this.http.post<BudgetDetail>(this.url, request);
  }

  update(id: number, request: BudgetUpdateRequest): Observable<BudgetDetail> {
    return this.http.put<BudgetDetail>(`${this.url}/${id}`, request);
  }

  remove(id: number): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`);
  }

  /** Copia os tetos de um mês para outro; devolve só os que foram criados. */
  copy(from: string, to: string): Observable<BudgetDetail[]> {
    const params = new HttpParams().set('from', from).set('to', to);
    return this.http.post<BudgetDetail[]>(`${this.url}/copy`, null, { params });
  }

  /** Alertas disparados (todos os meses) ou, com `month`, os de um mês. */
  getAlerts(options: { month?: string; includeNormal?: boolean } = {}): Observable<BudgetAlert[]> {
    let params = new HttpParams();
    if (options.month) params = params.set('month', options.month);
    if (options.includeNormal) params = params.set('includeNormal', 'true');
    return this.http.get<BudgetAlert[]>(`${this.url}/alerts`, { params });
  }

  markAlertRead(id: number): Observable<BudgetAlert> {
    return this.http.patch<BudgetAlert>(`${this.url}/alerts/${id}/read`, {});
  }

  /** "Avisar quando chegar em" padrão do perfil; 80% se não houver perfil. */
  getDefaultAlertPercentage(): Observable<number> {
    return this.http.get<{ defaultAlertPercentage: number | null }>('/api/v1/onboarding/summary').pipe(
      map(summary => Number(summary.defaultAlertPercentage) || DEFAULT_ALERT_PERCENTAGE),
      catchError(() => of(DEFAULT_ALERT_PERCENTAGE))
    );
  }
}
