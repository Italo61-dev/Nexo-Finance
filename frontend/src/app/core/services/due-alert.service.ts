import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DueAlert } from '../models/due-alert.models';

@Injectable({ providedIn: 'root' })
export class DueAlertService {
  private readonly http = inject(HttpClient);

  getAlerts(): Observable<DueAlert[]> {
    return this.http.get<DueAlert[]>('/api/v1/due-alerts');
  }

  markRead(alerts: Pick<DueAlert, 'kind' | 'referenceId' | 'dueDate'>[]): Observable<void> {
    const items = alerts.map(({ kind, referenceId, dueDate }) => ({ kind, referenceId, dueDate }));
    return this.http.post<void>('/api/v1/due-alerts/read', { items });
  }
}
