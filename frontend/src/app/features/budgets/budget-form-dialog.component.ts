import { Component, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Category } from '../../core/models/category.models';
import { BudgetDetail } from '../../core/models/budget.models';
import { BudgetService } from '../../core/services/budget.service';
import { formatCurrency, monthLabel, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { SelectComponent, SelectOption } from '../../shared/components/select/select.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface BudgetFormDialogData {
  month: string;
  /** Teto a editar; sem ele, cria um novo. */
  detail?: BudgetDetail;
  /** Categorias de despesa que ainda não têm teto no mês (só para criar). */
  categories: Category[];
  /** Categoria já escolhida (ex.: "Definir teto" na lista "Sem teto"). */
  categoryId?: number;
  /** Quanto cada categoria já gastou no mês. */
  spent: Record<number, number>;
  /** "Avisar quando chegar em" do perfil. */
  defaultAlertPercentage: number;
}

const ALERT_PRESETS = [70, 80, 90, 100];

/** Definir ou editar o teto de uma categoria no mês. */
@Component({
  selector: 'nexo-budget-form-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, SelectComponent],
  template: `
    <form class="sheet" (submit)="$event.preventDefault(); save()" novalidate>
      <header class="sheet-header">
        <div class="sheet-heading">
          <h2 class="sheet-title" id="budgetFormTitle">{{ isEdit ? 'Editar teto' : 'Definir teto' }}</h2>
          <p class="sheet-caption">{{ monthTitle }}</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (isEdit) {
        <p class="fixed-category"><mat-icon aria-hidden="true">category</mat-icon>{{ data.detail!.budget.categoryName }}</p>
      } @else {
        <div class="field">
          <label id="budgetCategoryLabel" for="budgetCategory">Categoria</label>
          <nexo-select inputId="budgetCategory" ariaLabelledBy="budgetCategoryLabel budgetCategory" placeholder="Escolha uma categoria"
                       [options]="categoryOptions()" [value]="categoryId()" [invalid]="submitted() && !categoryId()"
                       (valueChange)="categoryId.set($any($event))" />
          @if (submitted() && !categoryId()) {
            <p class="field-error" role="alert">Escolha uma categoria.</p>
          }
        </div>
      }

      <div class="field">
        <span class="label" id="budgetAmountLabel">Teto do mês</span>
        <label class="amount">
          <span class="currency">R$</span>
          <input
            #amountInput
            type="text"
            nexoMoneyInput
            placeholder="0,00"
            autocomplete="off"
            aria-labelledby="budgetAmountLabel"
            [value]="amountText()"
            (input)="amountText.set(value($event))"
            [attr.aria-invalid]="submitted() && !amount()"
          >
        </label>
        @if (submitted() && !amount()) {
          <p class="field-error" role="alert">Informe um valor maior que zero.</p>
        }
      </div>

      @if (categoryId()) {
        <div class="preview" [attr.data-status]="previewStatus()" role="status" aria-live="polite">
          <div class="preview-line">
            <span>Já gasto</span>
            <strong>{{ money(spent()) }}</strong>
          </div>
          @if (amount(); as limit) {
            <div class="bar" aria-hidden="true"><span [style.width.%]="previewWidth()"></span></div>
            <p class="preview-note">
              @if (spent() > limit) {
                Já passou {{ money(spent() - limit) }} do teto.
              } @else {
                {{ percent() }}% do teto · faltam {{ money(limit - spent()) }}
              }
            </p>
          }
        </div>
      }

      <fieldset class="field alert-field">
        <legend class="label">Avisar quando chegar em</legend>
        <div class="presets" role="radiogroup" aria-label="Avisar quando chegar em">
          @for (preset of presets; track preset) {
            <button type="button" class="preset" role="radio" [attr.aria-checked]="alertPercentage() === preset"
                    [class.active]="alertPercentage() === preset" (click)="setAlert(preset)">
              {{ preset }}%
            </button>
          }
          <label class="preset custom" [class.active]="!presets.includes(alertPercentage() ?? -1)">
            <input type="text" inputmode="numeric" maxlength="3" aria-label="Outro percentual"
                   [value]="presets.includes(alertPercentage() ?? -1) ? '' : alertPercentage() ?? ''"
                   placeholder="Outro" (input)="setCustomAlert($event)">
            <span>%</span>
          </label>
        </div>
        <p class="hint">Padrão do seu perfil: {{ data.defaultAlertPercentage }}%</p>
        @if (submitted() && !alertValid()) {
          <p class="field-error" role="alert">Use um valor de 1 a 100.</p>
        }
      </fieldset>

      <p class="recurring-note">
        <mat-icon aria-hidden="true">event_repeat</mat-icon>
        Vale para {{ monthTitle.toLocaleLowerCase('pt-BR') }} e os meses seguintes. Os meses anteriores não mudam.
      </p>

      @if (saveError()) {
        <p class="save-error" role="alert">{{ saveError() }}</p>
      }

      <footer class="sheet-footer">
        <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">
          @if (saving()) {
            <mat-spinner diameter="18"></mat-spinner>
          }
          {{ isEdit ? 'Salvar alterações' : 'Definir teto' }}
        </button>
      </footer>
    </form>
  `,
  styles: [`
    :host { display: block; }
    .sheet {
      display: flex; flex-direction: column; gap: 1.1rem; padding: 1.5rem;
      background: var(--nexo-surface); color: var(--nexo-text-primary); font-family: var(--nexo-font-family);
      box-sizing: border-box; max-height: 90dvh; overflow-y: auto;
    }
    .sheet-header { display: flex; align-items: flex-start; gap: 0.75rem; }
    .sheet-heading { flex: 1; min-width: 0; }
    .sheet-title { margin: 0; font-size: 1.2rem; font-weight: 700; }
    .sheet-caption { margin: 2px 0 0; font-size: 0.85rem; color: var(--nexo-text-muted); }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 36px; height: 36px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .fixed-category {
      display: flex; align-items: center; gap: 0.5rem; margin: 0; padding: 0.75rem 0.9rem;
      border-radius: var(--nexo-radius-md); background: var(--nexo-surface-secondary); font-weight: 600;
    }
    .fixed-category mat-icon { color: var(--nexo-text-muted); font-size: 20px; width: 20px; height: 20px; }
    .field { display: flex; flex-direction: column; gap: 0.4rem; border: none; padding: 0; margin: 0; min-width: 0; }
    .field label, .label { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); padding: 0; }
    .amount {
      display: flex; align-items: baseline; gap: 0.4rem; padding: 0.25rem 0 0.6rem;
      border-bottom: 2px solid var(--nexo-primary); color: var(--nexo-primary-text);
    }
    .currency { font-size: 1.3rem; font-weight: 700; }
    .amount input {
      flex: 1; min-width: 0; border: none; outline: none; background: transparent;
      font: inherit; font-size: 2.2rem; font-weight: 800; color: var(--nexo-text-primary); letter-spacing: -0.02em;
    }
    .amount input::placeholder { color: var(--nexo-text-muted); }
    .field-error { margin: 0; font-size: 0.8rem; color: var(--nexo-danger-text); }
    .preview {
      --tone: var(--nexo-primary);
      --tone-text: var(--nexo-primary-text);
      display: flex; flex-direction: column; gap: 0.5rem; padding: 0.8rem 0.9rem;
      border-radius: var(--nexo-radius-md); background: var(--nexo-surface-secondary);
    }
    .preview[data-status='WARNING'] { --tone: var(--nexo-warning); --tone-text: var(--nexo-warning-text); }
    .preview[data-status='LIMIT_REACHED'], .preview[data-status='EXCEEDED'] { --tone: var(--nexo-danger); --tone-text: var(--nexo-danger-text); }
    .preview-line { display: flex; justify-content: space-between; font-size: 0.9rem; color: var(--nexo-text-secondary); }
    .preview-line strong { color: var(--nexo-text-primary); }
    .bar { height: 6px; border-radius: 999px; background: var(--nexo-border); overflow: hidden; }
    .bar span { display: block; height: 100%; border-radius: inherit; background: var(--tone); transition: width 0.2s; }
    .preview-note { margin: 0; font-size: 0.8rem; color: var(--tone-text); font-weight: 600; }
    .presets { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 0.5rem; }
    .preset {
      display: inline-flex; align-items: center; justify-content: center; gap: 2px; min-height: 42px; padding: 0 0.4rem;
      font: inherit; font-size: 0.9rem; font-weight: 600; color: var(--nexo-text-secondary); cursor: pointer;
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md);
      box-sizing: border-box; min-width: 0;
    }
    .preset.active { color: var(--nexo-primary-text); border-color: var(--nexo-primary); background: var(--nexo-success-bg); }
    .preset:focus-visible, .preset:focus-within { outline: 2px solid var(--nexo-primary); outline-offset: 1px; }
    .custom input {
      width: 100%; min-width: 0; border: none; outline: none; background: transparent; text-align: right;
      font: inherit; color: inherit;
    }
    .custom input::placeholder { color: var(--nexo-text-muted); text-align: center; }
    .recurring-note { display: flex; align-items: center; gap: 8px; margin: 0; font-size: 0.8rem; color: var(--nexo-text-secondary); }
    .recurring-note mat-icon { font-size: 18px; width: 18px; height: 18px; color: var(--nexo-primary-text); flex-shrink: 0; }
    .hint { margin: 0; font-size: 0.78rem; color: var(--nexo-text-muted); }
    .save-error { margin: 0; padding: 0.7rem 0.9rem; border-radius: var(--nexo-radius-md); font-size: 0.88rem; color: var(--nexo-danger-text); background: var(--nexo-danger-bg); }
    .sheet-footer { display: flex; }
    .submit-btn {
      flex: 1; min-height: 50px; border-radius: var(--nexo-radius-md) !important; font-weight: 700;
      background: var(--nexo-primary-fill) !important; color: #fff !important;
    }
    .submit-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }

    @media (max-width: 600px) {
      .sheet { padding: 1rem 1.1rem calc(1.1rem + env(safe-area-inset-bottom)); max-height: 92dvh; }
      .sheet::before {
        content: ''; align-self: center; width: 40px; height: 4px; flex-shrink: 0; margin-bottom: -0.25rem;
        border-radius: 999px; background: var(--nexo-border);
      }
    }
  `]
})
export class BudgetFormDialogComponent implements OnInit {
  readonly data = inject<BudgetFormDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<BudgetFormDialogComponent>);
  private readonly budgetService = inject(BudgetService);
  private readonly injector = inject(Injector);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  readonly presets = ALERT_PRESETS;
  readonly isEdit = !!this.data.detail;
  readonly monthTitle = monthLabel(this.data.month);
  private readonly initial = this.data.detail?.budget;

  readonly categoryId = signal<number | null>(this.initial?.categoryId ?? this.data.categoryId ?? null);
  readonly amountText = signal(this.initial ? formatMoneyInput(this.initial.limitAmount) : '');
  readonly alertPercentage = signal<number | null>(this.initial ? Number(this.initial.alertPercentage) : this.data.defaultAlertPercentage);
  readonly saving = signal(false);
  readonly submitted = signal(false);
  readonly saveError = signal<string | null>(null);

  readonly categoryOptions = computed<SelectOption<number>[]>(() =>
    [...this.data.categories]
      .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
      .map(category => {
        const spent = this.data.spent[category.id] ?? 0;
        return { value: category.id, label: category.name, icon: 'trending_down', hint: spent ? `gasto ${formatCurrency(spent)}` : null };
      })
  );

  readonly amount = computed(() => {
    const value = parseMoney(this.amountText());
    return value && value > 0 ? value : null;
  });

  readonly spent = computed(() => {
    const id = this.categoryId();
    if (this.data.detail) return Number(this.data.detail.spentAmount);
    return id ? this.data.spent[id] ?? 0 : 0;
  });

  readonly percent = computed(() => {
    const limit = this.amount();
    return limit ? Math.round((this.spent() / limit) * 100) : 0;
  });

  readonly previewWidth = computed(() => Math.min(100, this.percent()));

  readonly previewStatus = computed(() => {
    const limit = this.amount();
    if (!limit) return 'NORMAL';
    if (this.spent() > limit) return 'EXCEEDED';
    if (this.spent() === limit) return 'LIMIT_REACHED';
    return this.percent() >= (this.alertPercentage() ?? this.data.defaultAlertPercentage) ? 'WARNING' : 'NORMAL';
  });

  readonly alertValid = computed(() => {
    const value = this.alertPercentage();
    return value !== null && value >= 1 && value <= 100;
  });

  ngOnInit(): void {
    if (this.isEdit || this.categoryId()) {
      afterNextRender(() => this.amountInput()?.nativeElement.focus(), { injector: this.injector });
    }
  }

  setAlert(value: number): void {
    this.alertPercentage.set(value);
  }

  setCustomAlert(event: Event): void {
    const raw = (event.target as HTMLInputElement).value.replace(/\D/g, '');
    this.alertPercentage.set(raw ? Number(raw) : null);
  }

  money(value: number): string {
    return formatCurrency(value);
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  save(): void {
    this.submitted.set(true);
    this.saveError.set(null);
    const limitAmount = this.amount();
    const categoryId = this.categoryId();
    if (!limitAmount || !categoryId || !this.alertValid() || this.saving()) return;

    // Igual ao padrão do perfil e sem valor próprio: continua seguindo o perfil.
    const followsProfile = !this.initial || this.initial.inheritedAlertPercentage;
    const alertPercentage = followsProfile && this.alertPercentage() === this.data.defaultAlertPercentage ? null : this.alertPercentage();

    this.saving.set(true);
    const call = this.initial
      ? this.budgetService.update(this.initial.id, { limitAmount, alertPercentage })
      : this.budgetService.create({ categoryId, referenceMonth: this.data.month, limitAmount, alertPercentage });
    call.subscribe({
      next: saved => {
        this.saving.set(false);
        this.dialogRef.close(saved);
      },
      error: error => {
        this.saving.set(false);
        if (isUnauthorized(error)) {
          this.dialogRef.close(DIALOG_UNAUTHORIZED);
          return;
        }
        this.saveError.set(resolveHttpErrorMessage(error));
      }
    });
  }

  close(): void {
    if (!this.saving()) this.dialogRef.close();
  }
}
