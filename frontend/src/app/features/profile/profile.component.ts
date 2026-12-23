import { Component, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatSnackBar } from '@angular/material/snack-bar';
import { AuthService } from '../../core/services/auth.service';
import { ProfileService } from '../../core/services/profile.service';
import { ProfileStore } from '../../core/services/profile.store';
import { PASSWORD_RULES, Profile, initials, isStrongPassword } from '../../core/models/profile.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { SkeletonLoaderComponent } from '../../shared/components/skeleton-loader/skeleton-loader.component';

const NAME_MIN = 2;
const NAME_MAX = 150;

/** Perfil (#136): ver os dados, mudar o nome e trocar (ou criar) a senha. */
@Component({
  selector: 'app-profile',
  standalone: true,
  imports: [MatIconModule, MatButtonModule, MatProgressSpinnerModule, SkeletonLoaderComponent],
  templateUrl: './profile.component.html',
  styleUrl: './profile.component.scss'
})
export class ProfileComponent {
  private readonly service = inject(ProfileService);
  private readonly store = inject(ProfileStore);
  private readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly snackBar = inject(MatSnackBar);

  readonly rules = PASSWORD_RULES;
  readonly nameMax = NAME_MAX;

  readonly profile = signal<Profile | null>(null);
  readonly loading = signal(true);
  readonly loadError = signal<string | null>(null);

  // Nome
  readonly name = signal('');
  readonly savingName = signal(false);
  readonly nameError = signal<string | null>(null);
  readonly nameChanged = computed(() => !!this.profile() && this.name().trim() !== this.profile()!.name);
  readonly nameValid = computed(() => this.name().trim().length >= NAME_MIN && this.name().trim().length <= NAME_MAX);

  // Senha
  readonly currentPassword = signal('');
  readonly newPassword = signal('');
  readonly confirmPassword = signal('');
  readonly showPasswords = signal(false);
  readonly savingPassword = signal(false);
  readonly passwordError = signal<string | null>(null);
  readonly passwordTouched = signal(false);
  readonly needsCurrent = computed(() => this.profile()?.hasPassword ?? true);
  readonly ruleStates = computed(() => this.rules.map(rule => ({ label: rule.label, ok: rule.test(this.newPassword()) })));
  readonly confirmMismatch = computed(() => !!this.confirmPassword() && this.confirmPassword() !== this.newPassword());
  readonly canSavePassword = computed(() =>
    (!this.needsCurrent() || !!this.currentPassword()) &&
    isStrongPassword(this.newPassword()) &&
    this.confirmPassword() === this.newPassword()
  );

  readonly avatar = computed(() => initials(this.profile()?.name ?? ''));
  readonly memberSince = computed(() => {
    const created = this.profile()?.createdAt;
    if (!created) return '';
    const date = new Date(created);
    return date.toLocaleDateString('pt-BR', { month: 'long', year: 'numeric' });
  });

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set(null);
    this.service.getProfile().subscribe({
      next: profile => {
        this.apply(profile);
        this.loading.set(false);
      },
      error: error => {
        this.loading.set(false);
        if (this.handleUnauthorized(error)) return;
        this.loadError.set(resolveHttpErrorMessage(error, 'Não foi possível carregar o perfil.'));
      }
    });
  }

  saveName(): void {
    if (!this.nameChanged() || this.savingName()) return;
    if (!this.nameValid()) {
      this.nameError.set(`O nome deve ter entre ${NAME_MIN} e ${NAME_MAX} caracteres.`);
      return;
    }
    this.savingName.set(true);
    this.nameError.set(null);
    this.service.updateName(this.name().trim()).subscribe({
      next: profile => {
        this.savingName.set(false);
        this.apply(profile);
        this.snackBar.open('Nome atualizado.', 'OK', { duration: 3000, panelClass: 'snackbar-success' });
      },
      error: error => {
        this.savingName.set(false);
        if (this.handleUnauthorized(error)) return;
        this.nameError.set(resolveHttpErrorMessage(error, 'Não foi possível salvar o nome.'));
      }
    });
  }

  savePassword(): void {
    this.passwordTouched.set(true);
    if (!this.canSavePassword() || this.savingPassword()) return;
    this.savingPassword.set(true);
    this.passwordError.set(null);
    const hadPassword = this.needsCurrent();
    this.service.changePassword(hadPassword ? this.currentPassword() : null, this.newPassword()).subscribe({
      next: () => {
        this.savingPassword.set(false);
        this.currentPassword.set('');
        this.newPassword.set('');
        this.confirmPassword.set('');
        this.passwordTouched.set(false);
        const profile = this.profile();
        if (profile && !profile.hasPassword) this.apply({ ...profile, hasPassword: true });
        this.snackBar.open(hadPassword ? 'Senha alterada.' : 'Senha criada. Agora você também pode entrar com e-mail e senha.', 'OK',
          { duration: 4000, panelClass: 'snackbar-success' });
      },
      error: error => {
        this.savingPassword.set(false);
        if (this.handleUnauthorized(error)) return;
        this.passwordError.set(resolveHttpErrorMessage(error, 'Não foi possível trocar a senha.'));
      }
    });
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  private apply(profile: Profile): void {
    this.profile.set(profile);
    this.name.set(profile.name);
    this.store.set(profile);
  }

  private handleUnauthorized(error: unknown): boolean {
    if (!isUnauthorized(error)) return false;
    this.authService.logout();
    this.router.navigate(['/login']);
    return true;
  }
}
