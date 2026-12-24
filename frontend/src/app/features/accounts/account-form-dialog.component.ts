import { Component, ElementRef, Injector, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Observable } from 'rxjs';
import {
  ACCOUNT_TYPE_OPTIONS,
  AccountType,
  AccountTypeOption,
  FinancialAccountRequest,
  accountTypeOption
} from '../../core/models/account.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { parseMoney } from '../../core/utils/date-format.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export const ACCOUNT_NAME_MAX_LENGTH = 100;
export const INSTITUTION_MAX_LENGTH = 100;

/** Resultado devolvido quando, ao criar, a pessoa escolhe "Cartão de crédito": segue para o cadastro do cartão. */
export interface OpenCardWizardResult {
  openCardWizard: true;
  name: string;
}

export function isOpenCardWizardResult(value: unknown): value is OpenCardWizardResult {
  return !!value && typeof value === 'object' && (value as OpenCardWizardResult).openCardWizard === true;
}

export interface AccountFormDialogData {
  mode: 'create' | 'edit';
  initial?: Partial<FinancialAccountRequest>;
  /** Chamada à API; o diálogo só fecha quando ela conclui com sucesso. */
  save: (value: FinancialAccountRequest) => Observable<unknown>;
}

type Step = 'type' | 'details';

const NAME_PLACEHOLDERS: Record<AccountType, string> = {
  CHECKING: 'Ex.: Conta salário',
  SAVINGS: 'Ex.: Reserva de emergência',
  CREDIT_CARD: 'Ex.: Cartão roxo',
  WALLET: 'Ex.: Dinheiro no bolso',
  INVESTMENT: 'Ex.: Corretora',
  OTHER: 'Ex.: Vale-refeição'
};

/**
 * Formulário de conta em duas etapas: primeiro o tipo, depois os dados daquele tipo.
 * "Cartão de crédito" não tem etapa de dados aqui: segue direto para o cadastro do cartão.
 */
@Component({
  selector: 'nexo-account-form-dialog',
  standalone: true,
  imports: [
    MoneyInputDirective,
    CommonModule,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatIconModule,
    MatProgressSpinnerModule
  ],
  template: `
    <div class="sheet">
      <header class="sheet-header">
        @if (step() === 'details' && canGoBackToTypes()) {
          <button type="button" class="icon-btn" (click)="backToTypes()" aria-label="Voltar para a escolha do tipo">
            <mat-icon>arrow_back</mat-icon>
          </button>
        }
        <div class="sheet-heading">
          <h2 class="sheet-title" id="accountFormTitle">{{ title() }}</h2>
          @if (step() === 'type') {
            <p class="sheet-subtitle">Escolha o tipo e depois preencha os dados.</p>
          }
        </div>
        <button type="button" class="icon-btn" (click)="onCancel()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (step() === 'type') {
        <ul class="type-list" role="list">
          @for (option of typeOptions(); track option.value) {
            <li>
              <button
                type="button"
                class="type-row"
                [class.current]="option.value === selectedType() && data.mode === 'edit'"
                (click)="pickType(option.value)"
              >
                <span class="type-icon" [attr.data-type]="option.value"><mat-icon>{{ option.icon }}</mat-icon></span>
                <span class="type-text">
                  <span class="type-label">{{ option.label }}</span>
                  <span class="type-description">{{ option.description }}</span>
                </span>
                <mat-icon class="chevron" aria-hidden="true">
                  {{ option.value === selectedType() && data.mode === 'edit' ? 'check' : 'chevron_right' }}
                </mat-icon>
              </button>
            </li>
          }
        </ul>
      } @else {
        <form class="details" [formGroup]="form" (ngSubmit)="onSubmit()" novalidate>
          <button type="button" class="type-summary" (click)="backToTypes()" [attr.aria-label]="'Tipo: ' + selectedOption().label + '. Trocar tipo'">
            <span class="type-icon" [attr.data-type]="selectedType()"><mat-icon>{{ selectedOption().icon }}</mat-icon></span>
            <span class="type-text">
              <span class="type-caption">Tipo</span>
              <span class="type-label">{{ selectedOption().label }}</span>
            </span>
            <span class="change-link">Trocar</span>
          </button>

          <div class="form-field">
            <label for="accountNameInput">Nome</label>
            <input
              #nameInput
              id="accountNameInput"
              type="text"
              class="form-input"
              formControlName="name"
              [attr.maxlength]="nameMaxLength"
              [attr.aria-invalid]="!!nameError()"
              aria-describedby="accountNameHint accountNameError"
              [placeholder]="namePlaceholder()"
              autocomplete="off"
              enterkeyhint="next"
            >
            <div class="field-hint" id="accountNameHint">
              <span>Não pode repetir na sua carteira</span>
              <span>{{ form.controls.name.value.length }}/{{ nameMaxLength }}</span>
            </div>
            <div class="field-error" id="accountNameError" role="alert" aria-live="polite">{{ nameError() }}</div>
          </div>

          <div class="form-field">
              <label for="accountInstitutionInput">Banco ou instituição <span class="optional">(opcional)</span></label>
              <input
                id="accountInstitutionInput"
                type="text"
                class="form-input"
                formControlName="institution"
                [attr.maxlength]="institutionMaxLength"
                placeholder="Ex.: Nubank, Itaú, Caixa"
                autocomplete="off"
                enterkeyhint="done"
              >
            </div>

          @if (data.mode === 'create') {
            <div class="form-field">
              <label for="accountBalanceInput">Saldo de hoje <span class="optional">(opcional)</span></label>
              <input
                id="accountBalanceInput"
                type="text"
                nexoMoneyInput [allowNegative]="true"
                class="form-input"
                formControlName="currentBalance"
                placeholder="R$ 0,00"
                autocomplete="off"
                enterkeyhint="done"
                aria-describedby="accountBalanceHint"
              >
              <div class="field-hint" id="accountBalanceHint">Quanto tem nela agora. Dá para ajustar depois.</div>
              @if (balanceError()) {
                <div class="field-error" role="alert">{{ balanceError() }}</div>
              }
            </div>
          }

          <footer class="sheet-footer">
            <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">
              @if (saving()) {
                <mat-spinner diameter="18"></mat-spinner>
              }
              {{ data.mode === 'create' ? 'Adicionar' : 'Salvar alterações' }}
            </button>
          </footer>
        </form>
      }
    </div>
  `,
  styles: [`
    :host { display: block; }
    .sheet {
      display: flex;
      flex-direction: column;
      gap: 1.25rem;
      padding: 1.5rem;
      background: var(--nexo-surface);
      color: var(--nexo-text-primary);
      font-family: var(--nexo-font-family);
      box-sizing: border-box;
      max-height: 90dvh;
      overflow-y: auto;
    }
    .sheet-header { display: flex; align-items: flex-start; gap: 0.75rem; }
    .sheet-heading { flex: 1; min-width: 0; }
    .sheet-title { margin: 0; font-size: 1.2rem; font-weight: 700; line-height: 36px; }
    .sheet-subtitle { margin: 0; font-size: 0.85rem; color: var(--nexo-text-muted); }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 36px; height: 36px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }

    /* Etapa 1: lista de tipos */
    .type-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 0.5rem; }
    .type-row, .type-summary {
      display: flex; align-items: center; gap: 0.9rem; width: 100%;
      padding: 0.8rem 0.9rem; min-height: 64px; box-sizing: border-box;
      font: inherit; text-align: left; color: inherit; cursor: pointer;
      background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-lg);
      transition: border-color var(--nexo-transition-fast), background var(--nexo-transition-fast), transform var(--nexo-transition-fast);
    }
    .type-row:hover { border-color: var(--nexo-primary); }
    .type-row:active { transform: scale(0.99); }
    .type-row:focus-visible, .type-summary:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .type-row.current { border-color: var(--nexo-primary); background: var(--nexo-success-bg); }
    .type-icon {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 42px; height: 42px; border-radius: var(--nexo-radius-md);
      background: var(--nexo-success-bg); color: var(--nexo-primary-text);
    }
    .type-icon[data-type="SAVINGS"] { background: rgba(59, 130, 246, 0.14); color: #3b82f6; }
    .type-icon[data-type="CREDIT_CARD"] { background: rgba(168, 85, 247, 0.14); color: #a855f7; }
    .type-icon[data-type="WALLET"] { background: rgba(245, 158, 11, 0.14); color: #f59e0b; }
    .type-icon[data-type="INVESTMENT"] { background: rgba(20, 184, 166, 0.14); color: #14b8a6; }
    .type-icon[data-type="OTHER"] { background: var(--nexo-surface-hover); color: var(--nexo-text-secondary); }
    .type-text { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 0.15rem; }
    .type-label { font-weight: 600; font-size: 0.98rem; }
    .type-description, .type-caption { font-size: 0.8rem; color: var(--nexo-text-muted); }
    .chevron { color: var(--nexo-text-muted); flex-shrink: 0; }
    .type-row.current .chevron { color: var(--nexo-primary-text); }

    /* Etapa 2: dados */
    .details { display: flex; flex-direction: column; gap: 1rem; }
    .type-summary { min-height: 56px; padding: 0.6rem 0.9rem; }
    .change-link { font-size: 0.85rem; font-weight: 600; color: var(--nexo-primary-text); }
    .form-field { display: flex; flex-direction: column; gap: 0.4rem; }
    .form-field label { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .optional { font-weight: 400; color: var(--nexo-text-muted); }
    .form-input {
      width: 100%; box-sizing: border-box; padding: 0.85rem 0.95rem; font: inherit; font-size: 1rem;
      color: var(--nexo-text-primary); background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md);
      transition: border-color var(--nexo-transition-fast), box-shadow var(--nexo-transition-fast);
    }
    .form-input:focus { outline: none; border-color: var(--nexo-primary); box-shadow: 0 0 0 3px var(--nexo-primary-glow); }
    .form-input[aria-invalid="true"] { border-color: var(--nexo-danger); }
    .field-hint { display: flex; justify-content: space-between; gap: 0.5rem; font-size: 0.75rem; color: var(--nexo-text-muted); }
    .field-error { min-height: 1rem; font-size: 0.8rem; color: var(--nexo-danger-text); }
    .sheet-footer { display: flex; margin-top: 0.25rem; }
    .submit-btn {
      flex: 1; min-height: 48px; border-radius: var(--nexo-radius-md) !important;
      background: var(--nexo-primary-fill) !important; color: #fff !important; font-weight: 600;
    }
    .submit-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }

    /* Celular: vira "gaveta" presa embaixo (o painel é ajustado em styles.scss) */
    @media (max-width: 600px) {
      .sheet {
        padding: 1rem 1.1rem calc(1.1rem + env(safe-area-inset-bottom));
        max-height: 92dvh;
      }
      .sheet::before {
        content: '';
        align-self: center;
        width: 40px; height: 4px; flex-shrink: 0;
        margin-bottom: -0.25rem;
        border-radius: 999px;
        background: var(--nexo-border);
      }
    }
  `]
})
export class AccountFormDialogComponent {
  readonly data = inject<AccountFormDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<AccountFormDialogComponent>);
  private readonly nameInput = viewChild<ElementRef<HTMLInputElement>>('nameInput');
  private readonly injector = inject(Injector);

  readonly nameMaxLength = ACCOUNT_NAME_MAX_LENGTH;
  readonly institutionMaxLength = INSTITUTION_MAX_LENGTH;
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
    currentBalance: new FormControl('', { nonNullable: true })
  });

  /** Saldo de hoje digitado (#126); aceita negativo, ex.: "-150,00". */
  private balanceValue(): number | null {
    return parseMoney(this.form.controls.currentBalance.value.replace(/^R\$\s*/, ''));
  }

  balanceError(): string | null {
    if (!this.submitted()) return null;
    const raw = this.form.controls.currentBalance.value.trim();
    return raw && this.balanceValue() === null ? 'Digite um valor, ex.: 1.250,00' : null;
  }

  /** Ao criar, começa pela escolha do tipo; ao editar, direto nos dados. */
  readonly step = signal<Step>(this.data.mode === 'create' ? 'type' : 'details');
  readonly selectedType = signal<AccountType>(this.data.initial?.type ?? 'CHECKING');
  readonly selectedOption = computed<AccountTypeOption>(() => accountTypeOption(this.selectedType()));
  readonly namePlaceholder = computed(() => NAME_PLACEHOLDERS[this.selectedType()]);

  /** Ao editar, cartão de crédito não aparece: o cartão tem cadastro próprio. */
  readonly typeOptions = computed(() =>
    this.data.mode === 'edit' ? ACCOUNT_TYPE_OPTIONS.filter(option => option.value !== 'CREDIT_CARD') : ACCOUNT_TYPE_OPTIONS
  );

  readonly title = computed(() => {
    if (this.step() === 'type') return this.data.mode === 'create' ? 'O que você quer adicionar?' : 'Trocar tipo';
    return this.data.mode === 'create' ? `Adicionar ${this.selectedOption().label.toLocaleLowerCase('pt-BR')}` : `Editar ${this.selectedOption().label.toLocaleLowerCase('pt-BR')}`;
  });

  constructor() {
    this.form.valueChanges.subscribe(() => this.serverError.set(null));
  }

  canGoBackToTypes(): boolean {
    return this.data.mode === 'create';
  }

  pickType(type: AccountType): void {
    if (this.data.mode === 'create' && type === 'CREDIT_CARD') {
      this.dialogRef.close({ openCardWizard: true, name: this.form.controls.name.value.trim() } satisfies OpenCardWizardResult);
      return;
    }
    this.selectedType.set(type);
    this.step.set('details');
    this.serverError.set(null);
    afterNextRender(() => this.nameInput()?.nativeElement.focus(), { injector: this.injector });
  }

  backToTypes(): void {
    if (!this.saving()) this.step.set('type');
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
    const type = this.selectedType();
    const institution = this.form.controls.institution.value.trim();
    if (!name || name.length > ACCOUNT_NAME_MAX_LENGTH || institution.length > INSTITUTION_MAX_LENGTH || this.balanceError() || this.saving()) {
      return;
    }

    this.saving.set(true);
    const request: FinancialAccountRequest = { name, institution: institution || null, type };
    if (this.data.mode === 'create') request.currentBalance = this.balanceValue();
    this.data.save(request).subscribe({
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
