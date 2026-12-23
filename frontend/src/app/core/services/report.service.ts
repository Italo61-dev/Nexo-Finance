import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ReportOverview } from '../models/report.models';

@Injectable({ providedIn: 'root' })
export class ReportService {
  private readonly http = inject(HttpClient);

  /** Gastos do mês por categoria e entradas/saídas dos últimos meses até ele. */
  getOverview(month: string, months = 6): Observable<ReportOverview> {
    const params = new HttpParams().set('month', month).set('months', months);
    return this.http.get<ReportOverview>('/api/v1/reports/overview', { params });
  }
}
