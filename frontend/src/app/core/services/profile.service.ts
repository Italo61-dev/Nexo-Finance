import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Profile } from '../models/profile.models';

@Injectable({ providedIn: 'root' })
export class ProfileService {
  private readonly http = inject(HttpClient);

  getProfile(): Observable<Profile> {
    return this.http.get<Profile>('/api/v1/users/me');
  }

  updateName(name: string): Observable<Profile> {
    return this.http.put<Profile>('/api/v1/users/me', { name });
  }

  changePassword(currentPassword: string | null, newPassword: string): Observable<void> {
    return this.http.put<void>('/api/v1/users/me/password', { currentPassword, newPassword });
  }
}
