import { Injectable, inject, signal } from '@angular/core';
import { catchError, of } from 'rxjs';
import { Profile } from '../models/profile.models';
import { ProfileService } from './profile.service';

/** Perfil do usuário logado, usado pelo menu e pela tela de perfil (#136). */
@Injectable({ providedIn: 'root' })
export class ProfileStore {
  private readonly service = inject(ProfileService);
  readonly profile = signal<Profile | null>(null);

  load(): void {
    this.service.getProfile().pipe(catchError(() => of(null))).subscribe(profile => {
      if (profile) this.profile.set(profile);
    });
  }

  set(profile: Profile): void {
    this.profile.set(profile);
  }

  clear(): void {
    this.profile.set(null);
  }
}
