import { Component, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Observable } from 'rxjs';
import { CategoryType } from '../../core/models/category.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';

export const NAME_MAX_LENGTH = 100;

export interface CategoryFormValue {
  name: string;
  type: CategoryType;
}

export interface CategoryFormDialogData {
  kind: 'category' | 'subcategory';
  mode: 'create' | 'edit';
  initialName?: string;
  initialType?: CategoryType;
  /** Nome da categoria pai (apenas para subcategoria). */
  parentName?: string;
  /** Chamada à API; o diálogo só fecha quando ela conclui com sucesso. */
  save: (value: CategoryFormValue) => Observable<unknown>;
}

/** Resultado especial devolvido quando a sessão expirou durante o salvamento. */
export const DIALOG_UNAUTHORIZED = 'UNAUTHORIZED' as const;

@Component({
  selector: 'nexo-category-form-dialog',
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
        <h2 class="dialog-title" id="categoryFormTitle">{{ title }}</h2>
        <button type="button" class="icon-btn" (click)="onCancel()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      <div class="dialog-body">
        @if (data.kind === 'subcategory' && data.parentName) {
          <p class="parent-label">Categoria: <strong>{{ data.parentName }}</strong></p>
        }

        <div class="form-field">
          <label for="categoryNameInput">{{ data.kind === 'category' ? 'Nome da categoria' : 'Nome da subcategoria' }} *</label>
          <input
            id="categoryNameInput"
            type="text"
            class="form-input"
            formControlName="name"
            [attr.maxlength]="maxLength"
            [attr.aria-invalid]="!!fieldError()"
            aria-describedby="categoryNameHint categoryNameError"
            [placeholder]="data.kind === 'category' ? 'Ex.: Pets, Assinaturas, Freelance' : 'Ex.: Ração, Veterinário, Streaming'"
            cdkFocusInitial
            autocomplete="off"
          >
          <div class="field-hint" id="categoryNameHint">
            <span>{{ data.kind === 'category' ? 'Não pode repetir no mesmo tipo' : 'Não pode repetir nesta categoria' }}</span>
            <span>{{ nameLength }}/{{ maxLength }}</span>
          </div>
          <div class="field-error" id="categoryNameError" role="alert" aria-live="polite">{{ fieldError() }}</div>
        </div>

        @if (data.kind === 'category') {
          <fieldset class="form-field type-fieldset">
            <legend>Tipo *</legend>
            <div class="type-selector">
              <label class="type-option">
                <input type="radio" formControlName="type" value="EXPENSE">
                <span class="type-option-card">
                  <mat-icon>trending_down</mat-icon>
                  Despesa
                </span>
              </label>
              <label class="type-option">
                <input type="radio" formControlName="type" value="INCOME">
                <span class="type-option-card">
                  <mat-icon>trending_up</mat-icon>
                  Receita
                </span>
              </label>
            </div>
          </fieldset>
        }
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
    .parent-label { margin: 0; font-size: 0.85rem; color: var(--nexo-text-secondary); }
    .parent-label strong { color: var(--nexo-text-primary); }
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
    .type-selector { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; margin-top: 0.4rem; }
    .type-option { cursor: pointer; }
    .type-option input { position: absolute; opacity: 0; pointer-events: none; }
    .type-option-card {
      display: flex; align-items: center; justify-content: center; gap: 0.5rem;
      padding: 0.75rem; border-radius: var(--nexo-radius-md);
      border: 1px solid var(--nexo-border); background: var(--nexo-surface-secondary);
      color: var(--nexo-text-secondary); font-weight: 600; font-size: 0.9rem;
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
export class CategoryFormDialogComponent {
  readonly data = inject<CategoryFormDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<CategoryFormDialogComponent>);

  readonly maxLength = NAME_MAX_LENGTH;
  readonly saving = signal(false);
  readonly serverError = signal<string | null>(null);
  readonly submitted = signal(false);

  readonly form = new FormGroup({
    name: new FormControl(this.data.initialName ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(NAME_MAX_LENGTH)]
    }),
    type: new FormControl<CategoryType>(this.data.initialType ?? 'EXPENSE', { nonNullable: true })
  });

  constructor() {
    this.form.valueChanges.subscribe(() => this.serverError.set(null));
  }

  get title(): string {
    const noun = this.data.kind === 'category' ? 'categoria' : 'subcategoria';
    return this.data.mode === 'create' ? `Nova ${noun}` : `Editar ${noun}`;
  }

  get nameLength(): number {
    return this.form.controls.name.value.length;
  }

  fieldError(): string | null {
    if (this.serverError()) {
      return this.serverError();
    }
    if (!this.submitted()) {
      return null;
    }
    const name = this.form.controls.name.value.trim();
    if (!name) {
      return 'O nome é obrigatório.';
    }
    if (name.length > NAME_MAX_LENGTH) {
      return `O nome deve ter no máximo ${NAME_MAX_LENGTH} caracteres.`;
    }
    return null;
  }

  onSubmit(): void {
    this.submitted.set(true);
    const name = this.form.controls.name.value.trim();
    if (!name || name.length > NAME_MAX_LENGTH || this.saving()) {
      return;
    }

    this.saving.set(true);
    this.data.save({ name, type: this.form.controls.type.value }).subscribe({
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
