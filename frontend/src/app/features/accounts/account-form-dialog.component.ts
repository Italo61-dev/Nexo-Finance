import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Observable } from 'rxjs';
import { ACCOUNT_TYPE_OPTIONS, AccountType, FinancialAccountRequest } from '../../core/models/account.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

export const ACCOUNT_NAME_MAX_LENGTH = 100;
export const INSTITUTION_MAX_LENGTH = 100;

export interface AccountFormDialogData {
  mode: 'create' | 'edit';
  initial?: Partial<FinancialAccountRequest>;
  /** Chamada à API; o diálogo só fecha quando ela conclui com sucesso. */
  save: (value: FinancialAccountRequest) => Observable<unknown>;
}

@Component({
  selector: 'nexo-account-form-dialog',
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule
  ],
  template: `
    <form class="form-dialog" [formGroup]="form" (ngSubmit)="onSubmit()" novalidate>
      <header class="dialog-header">
        <h2 class="dialog-title" id="accountFormTitle">{{ data.mode === 'create' ? 'Nova conta' : 'Editar conta' }}</h2>
        <button type="button" class="icon-btn" (click)="onCancel()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      <div class="dialog-body">
        <div class="form-field">
          <label for="accountNameInput">Nome da conta *</label>
          <input
            id="accountNameInput"
            type="text"
            class="form-input"
            formControlName="name"
            [attr.maxlength]="nameMaxLength"
            [attr.aria-invalid]="!!nameError()"
            aria-describedby="accountNameHint accountNameError"
            placeholder="Ex.: Conta salário, Cartão roxo, Carteira"
            cdkFocusInitial
            autocomplete="off"
          >
          <div class="field-hint" id="accountNameHint">
            <span>Não pode repetir entre suas contas</span>
            <span>{{ form.controls.name.value.length }}/{{ nameMaxLength }}</span>
          </div>
          <div class="field-error" id="accountNameError" role="alert" aria-live="polite">{{ nameError() }}</div>
        </div>

        <div class="form-field">
          <label for="accountInstitutionInput">Instituição <span class="optional">(opcional)</span></label>
          <input
            id="accountInstitutionInput"
            type="text"
            class="form-input"
            formControlName="institution"
            [attr.maxlength]="institutionMaxLength"
            placeholder="Ex.: Nubank, Itaú, Caixa"
            autocomplete="off"
          >
        </div>

        <fieldset class="form-field type-fieldset">
          <legend>Tipo *</legend>
          <div class="type-selector">
            @for (option of typeOptions; track option.value) {
              <label class="type-option">
                <input type="radio" formControlName="type" [value]="option.value">
                <span class="type-option-card">
                  <mat-icon>{{ option.icon }}</mat-icon>
                  {{ option.label }}
                </span>
              </label>
            }
          </div>
        </fieldset>
      </div>

      <footer class="dialog-footer">
        <button mat-stroked-button type="button" (click)="onCancel()" [disabled]="saving()">Cancelar</button>
        <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">
          @if (saving()) {
            <mat-spinner diameter="18"></mat-spinner>
          }
          {{ data.mode === 'create' ? 'Criar' : 'Salvar alterações' }}
        </button>
      </footer>
    </form>
  `,
  styles: [`
    .form-dialog {
      background: var(--nexo-surface);
      color: var(--nexo-text-primary);
      font-family: var(--nexo-font-family);
      display: flex;
      flex-direction: column;
      gap: 1.25rem;
      padding: 1.5rem;
      border-radius: var(--nexo-radius-xl);
      width: 100%;
      box-sizing: border-box;
    }
    :host-context(.nexo-bottom-sheet) .form-dialog {
      border-radius: 24px 24px 0 0;
      padding-bottom: calc(1.25rem + env(safe-area-inset-bottom));
    }
    :host-context(.nexo-bottom-sheet) .form-dialog::before {
      content: '';
      align-self: center;
      width: 40px;
      height: 4px;
      margin: -0.5rem 0 -0.25rem;
      border-radius: 999px;
      background: var(--nexo-border);
    }
    :host-context(.nexo-bottom-sheet) .dialog-footer button { flex: 1; min-height: 46px; }
    .dialog-header { display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
    .dialog-title { margin: 0; font-size: 1.15rem; font-weight: 700; }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center;
      width: 36px; height: 36px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .dialog-body { display: flex; flex-direction: column; gap: 1rem; }
    .optional { font-weight: 400; color: var(--nexo-text-muted); }
    .form-field { display: flex; flex-direction: column; gap: 0.4rem; border: none; padding: 0; margin: 0; }
    .form-field label, .form-field legend { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); padding: 0; }
    .form-input {
      width: 100%; padding: 0.75rem 0.9rem; font: inherit; font-size: 0.95rem;
      color: var(--nexo-text-primary); background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md);
      transition: border-color var(--nexo-transition-fast), box-shadow var(--nexo-transition-fast);
    }
    .form-input:focus { outline: none; border-color: var(--nexo-primary); box-shadow: 0 0 0 3px var(--nexo-primary-glow); }
    .form-input[aria-invalid="true"] { border-color: var(--nexo-danger); }
    .field-hint { display: flex; justify-content: space-between; font-size: 0.75rem; color: var(--nexo-text-muted); }
    .field-error { min-height: 1rem; font-size: 0.8rem; color: var(--nexo-danger); }
    .type-selector { display: grid; grid-template-columns: repeat(3, 1fr); gap: 0.5rem; margin-top: 0.4rem; }
    .type-option { cursor: pointer; }
    .type-option input { position: absolute; opacity: 0; pointer-events: none; }
    .type-option-card {
      display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 0.3rem;
      min-height: 72px; padding: 0.6rem 0.4rem; border-radius: var(--nexo-radius-md); text-align: center; line-height: 1.2;
      border: 1px solid var(--nexo-border); background: var(--nexo-surface-secondary);
      color: var(--nexo-text-secondary); font-weight: 600; font-size: 0.78rem;
      transition: all var(--nexo-transition-fast);
    }
    .type-option input:checked + .type-option-card {
      border-color: var(--nexo-primary); color: var(--nexo-primary); background: var(--nexo-success-bg);
    }
    .type-option input:focus-visible + .type-option-card { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .dialog-footer { display: flex; justify-content: flex-end; gap: 0.75rem; flex-wrap: wrap; }
    .submit-btn { background: var(--nexo-primary) !important; color: #fff !important; }
    .dialog-footer button[mat-stroked-button] { color: var(--nexo-text-primary); border-color: var(--nexo-border); }
    .submit-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }
  `]
})
export class AccountFormDialogComponent {
  readonly data = inject<AccountFormDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<AccountFormDialogComponent>);

  readonly nameMaxLength = ACCOUNT_NAME_MAX_LENGTH;
  readonly institutionMaxLength = INSTITUTION_MAX_LENGTH;
  readonly typeOptions = ACCOUNT_TYPE_OPTIONS;
  readonly saving = signal(false);
  readonly serverError = signal<string | null>(null);
  readonly submitted = signal(false);

  readonly form = new FormGroup({
    name: new FormControl(this.data.initial?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(ACCOUNT_NAME_MAX_LENGTH)]
    }),
    institution: new FormControl(this.data.initial?.institution ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(INSTITUTION_MAX_LENGTH)]
    }),
    type: new FormControl<AccountType>(this.data.initial?.type ?? 'CHECKING', { nonNullable: true })
  });

  constructor() {
    this.form.valueChanges.subscribe(() => this.serverError.set(null));
  }

  nameError(): string | null {
    if (this.serverError()) return this.serverError();
    if (!this.submitted()) return null;
    if (!this.form.controls.name.value.trim()) return 'O nome é obrigatório.';
    return null;
  }

  onSubmit(): void {
    this.submitted.set(true);
    const name = this.form.controls.name.value.trim();
    const institution = this.form.controls.institution.value.trim();
    if (!name || name.length > ACCOUNT_NAME_MAX_LENGTH || institution.length > INSTITUTION_MAX_LENGTH || this.saving()) {
      return;
    }

    this.saving.set(true);
    this.data.save({ name, institution: institution || null, type: this.form.controls.type.value }).subscribe({
      next: result => {
        this.saving.set(false);
        this.dialogRef.close(result ?? true);
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) {
          this.dialogRef.close(DIALOG_UNAUTHORIZED);
          return;
        }
        this.serverError.set(resolveHttpErrorMessage(error));
      }
    });
  }

  onCancel(): void {
    this.dialogRef.close();
  }
}
