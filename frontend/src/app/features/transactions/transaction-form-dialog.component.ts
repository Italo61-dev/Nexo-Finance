import { Component, DestroyRef, ElementRef, Injector, OnInit, afterNextRender, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { Category, Subcategory } from '../../core/models/category.models';
import { FinancialAccount, accountTypeOption } from '../../core/models/account.models';
import { SelectComponent, SelectOption } from '../../shared/components/select/select.component';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';
import { BillingCycle } from '../../core/models/credit-card.models';
import { Transaction, TransactionRequest, TransactionType, countsInAnotherMonth, paymentDateFor } from '../../core/models/transaction.models';
import { CategoryService } from '../../core/services/category.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { TransactionService } from '../../core/services/transaction.service';
import { RecurringTransactionService } from '../../core/services/recurring-transaction.service';
import { RecurringTransaction, RecurringTransactionRequest } from '../../core/models/recurring-transaction.models';
import { addMonths, capitalize, dayMonth, formatCurrency, isoDate, monthLabel, monthName, parseMoney, formatMoneyInput } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

/** Valor de cada parcela (a 1ª leva a sobra dos centavos; aqui, o valor das demais). */
function installmentValue(total: number, count: number): number {
  return Math.floor((total * 100) / count) / 100;
}

export interface TransactionFormDialogData {
  /** Lançamento a editar; sem ele, cria um novo. */
  transaction?: Transaction;
  /** Tipo já escolhido (ex.: atalho "Nova receita"). */
  type?: TransactionType;
  categories: Category[];
  accounts: FinancialAccount[];
  /** Aberto pelo cartão (detalhe da fatura, #116): conta já escolhida e a escolha é Despesa ou Estorno. */
  cardAccountId?: number;
  /** Editar uma repetição (#125): muda as próximas ocorrências a pagar. */
  recurring?: RecurringTransaction;
}

type Step = 'type' | 'details';

/** Resultado quando a pessoa pede para criar uma categoria antes de lançar. */
export const OPEN_CATEGORIES = 'OPEN_CATEGORIES';
/** Escolheu "Transferência" na primeira etapa (#127): quem abriu mostra o formulário de transferência. */
export const OPEN_TRANSFER = 'OPEN_TRANSFER';

const DESCRIPTION_MAX = 255;

/**
 * Lançamento em duas etapas: primeiro despesa ou receita, depois valor, descrição, data,
 * categoria e conta. Em compra no cartão, mostra em qual fatura entra antes de salvar.
 */
@Component({
  selector: 'nexo-transaction-form-dialog',
  standalone: true,
  imports: [MoneyInputDirective, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule, SelectComponent, DatePickerComponent],
  template: `
    <div class="sheet">
      <header class="sheet-header">
        @if (step() === 'details' && !isEdit) {
          <button type="button" class="icon-btn" (click)="step.set('type')" [attr.aria-label]="fromCard ? 'Voltar para despesa ou estorno' : 'Voltar para despesa ou receita'">
            <mat-icon>arrow_back</mat-icon>
          </button>
        }
        <div class="sheet-heading">
          <h2 class="sheet-title" id="transactionFormTitle">{{ title() }}</h2>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar">
          <mat-icon>close</mat-icon>
        </button>
      </header>

      @if (step() === 'type') {
        <div class="type-grid">
          <button type="button" class="type-card expense" (click)="pickType('EXPENSE')">
            <span class="type-icon"><mat-icon>south_east</mat-icon></span>
            <span class="type-label">Despesa</span>
            <span class="type-description">Dinheiro que sai</span>
          </button>
          @if (fromCard) {
            <button type="button" class="type-card income" (click)="pickRefund()">
              <span class="type-icon"><mat-icon>undo</mat-icon></span>
              <span class="type-label">Estorno</span>
              <span class="type-description">Devolução que volta para o cartão</span>
            </button>
          } @else {
            <button type="button" class="type-card income" (click)="pickType('INCOME')">
              <span class="type-icon"><mat-icon>north_east</mat-icon></span>
              <span class="type-label">Receita</span>
              <span class="type-description">Dinheiro que entra</span>
            </button>
            <button type="button" class="type-card transfer wide" (click)="pickTransfer()">
              <span class="type-icon"><mat-icon>swap_horiz</mat-icon></span>
              <span class="type-text">
                <span class="type-label">Transferência</span>
                <span class="type-description">Entre suas contas. Não é gasto nem receita</span>
              </span>
            </button>
          }
        </div>
      } @else {
        <form class="details" (submit)="$event.preventDefault(); save()" novalidate>
          <label class="amount" [class.income]="type() === 'INCOME' || refundMode()">
            <span class="sr-only">Valor</span>
            <span class="currency">R$</span>
            <input
              #amountInput
              type="text"
              nexoMoneyInput
              placeholder="0,00"
              autocomplete="off"
              [value]="amountText()"
              (input)="amountText.set(value($event))"
              [attr.aria-invalid]="submitted() && !amountValue()"
            >
          </label>
          @if (submitted() && !amountValue()) {
            <p class="field-error" role="alert">Informe um valor maior que zero.</p>
          }

          <div class="field">
            <label for="txDescription">Descrição</label>
            <input
              id="txDescription"
              type="text"
              class="input"
              [placeholder]="refundMode() ? 'Ex.: Devolução do fone' : type() === 'EXPENSE' ? 'Ex.: Mercado, Uber, Aluguel' : 'Ex.: Salário, Freela'"
              [attr.maxlength]="descriptionMax"
              autocomplete="off"
              [value]="description()"
              (input)="description.set(value($event))"
              [attr.aria-invalid]="submitted() && !description().trim()"
            >
            @if (submitted() && !description().trim()) {
              <p class="field-error" role="alert">Informe uma descrição.</p>
            }
          </div>

          <div class="field">
            <label id="txDateLabel" for="txDate">{{ dateLabel() }}</label>
            <nexo-date-picker inputId="txDate" ariaLabelledBy="txDateLabel txDate" [value]="date()" (valueChange)="setDate($event)" />
          </div>

          @if (choosesMonth()) {
            <fieldset class="field month-field">
              <legend>{{ type() === 'EXPENSE' ? 'Conta no teto de' : 'Conta para o mês de' }}</legend>
              <div class="month-options">
                @for (option of monthOptions(); track option.previous) {
                  <label class="month-option">
                    <input type="radio" name="txPlanningMonth" [checked]="previousMonth() === option.previous" (change)="previousMonth.set(option.previous)">
                    <span>{{ option.label }}</span>
                  </label>
                }
              </div>
              @if (previousMonth()) {
                <p class="field-hint">{{ previousMonthHint() }}</p>
              }
            </fieldset>
          }

          @if (categoriesOfType().length === 0) {
            <div class="no-category" role="alert">
              <p>Você ainda não tem categoria de {{ type() === 'EXPENSE' ? 'despesa' : 'receita' }}.</p>
              <button type="button" class="link-btn" (click)="goToCategories()">Criar categoria</button>
            </div>
          } @else {
          <div class="field">
            <label id="txCategoryLabel" for="txCategory">Categoria</label>
            <nexo-select inputId="txCategory" ariaLabelledBy="txCategoryLabel txCategory" placeholder="Escolha uma categoria"
                         [options]="categoryOptions()" [value]="categoryId()" [invalid]="submitted() && !categoryId()"
                         (valueChange)="pickCategory($any($event))" />
            @if (submitted() && !categoryId()) {
              <p class="field-error" role="alert">Escolha uma categoria.</p>
            }
          </div>
          }

          @if (subcategories().length) {
            <div class="field">
              <label id="txSubcategoryLabel" for="txSubcategory">Subcategoria <span class="optional">(opcional)</span></label>
              <nexo-select inputId="txSubcategory" ariaLabelledBy="txSubcategoryLabel txSubcategory"
                           [options]="subcategoryOptions()" [value]="subcategoryId()"
                           (valueChange)="pickSubcategory($any($event))" />
            </div>
          }

          <div class="field">
            <label id="txAccountLabel" for="txAccount">{{ refundMode() ? 'Cartão' : type() === 'EXPENSE' ? 'Pago com' : 'Recebido em' }} @if (!refundMode()) {<span class="optional">(opcional)</span>}</label>
            <nexo-select inputId="txAccount" ariaLabelledBy="txAccountLabel txAccount"
                         [options]="accountOptions()" [value]="accountId()"
                         (valueChange)="pickAccount($any($event))" />
          </div>

          @if (canPlan()) {
            <label class="toggle">
              <input type="checkbox" [checked]="planned()" (change)="setPlanned(checked($event))">
              <span class="switch" aria-hidden="true"></span>
              <span>Planejado (ainda não comprei)</span>
            </label>
          }

          @if (refundMode()) {
            <div class="invoice" role="status" aria-live="polite">
              <mat-icon aria-hidden="true">undo</mat-icon>
              @if (cycle(); as c) {
                <p>
                  Volta como crédito na <strong>fatura de {{ month(c.planningMonth) }}</strong>
                  (vence {{ short(c.dueDate) }}) e libera o teto da categoria em <strong>{{ month(c.planningMonth) }}</strong>.
                </p>
              } @else if (cycleMissing()) {
                <p>Complete os dados deste cartão na Carteira para saber em qual fatura o estorno entra.</p>
              } @else {
                <p>Calculando a fatura…</p>
              }
            </div>
            @if (refundError()) {
              <p class="field-error" role="alert">{{ refundError() }}</p>
            }
          } @else if (plans()) {
            <div class="invoice" role="status" aria-live="polite">
              <mat-icon aria-hidden="true">event_note</mat-icon>
              @if (cycle(); as c) {
                <p>
                  Reserva o valor no teto de <strong>{{ month(c.planningMonth) }}</strong>{{ repeat() ? ' todo mês' : '' }},
                  sem entrar na fatura nem usar o limite. Quando comprar, toque em <strong>Já comprei</strong>.
                </p>
              } @else if (cycleMissing()) {
                <p>Complete os dados deste cartão na Carteira para saber em qual teto o planejado entra.</p>
              } @else {
                <p>Calculando a fatura…</p>
              }
            </div>
          } @else if (isCard() && !repeat()) {
            <div class="field">
              <label id="txInstallmentsLabel" for="txInstallments">Parcelas</label>
              <nexo-select inputId="txInstallments" ariaLabelledBy="txInstallmentsLabel txInstallments"
                           [options]="installmentOptions()" [value]="installments()"
                           (valueChange)="installments.set(Number($event) || 1)" />
              @if (editsInstallments) {
                <p class="field-hint">Vale para a compra inteira: o valor é o total e a data é a da compra.</p>
              }
            </div>
            <div class="invoice" role="status" aria-live="polite">
              <mat-icon aria-hidden="true">credit_card</mat-icon>
              @if (cycle(); as c) {
                @if (installments() > 1) {
                  <p>
                    A 1ª parcela entra na <strong>fatura de {{ month(c.planningMonth) }}</strong>
                    (vence {{ short(c.dueDate) }}) e as outras {{ installments() - 1 }} nas faturas seguintes.
                    Cada parcela conta no teto do mês da sua fatura.
                  </p>
                } @else {
                  <p>
                    Entra na <strong>fatura de {{ month(c.planningMonth) }}</strong>
                    (fecha {{ short(c.closingDate) }}, vence {{ short(c.dueDate) }})
                    e conta no teto de <strong>{{ month(c.planningMonth) }}</strong>.
                  </p>
                }
              } @else if (cycleMissing()) {
                <p>Complete os dados deste cartão na Carteira para saber em qual fatura a compra entra.</p>
              } @else {
                <p>Calculando a fatura…</p>
              }
            </div>
          } @else if (!repeat()) {
            <label class="toggle">
              <input type="checkbox" [checked]="paid()" (change)="setPaid(checked($event))">
              <span class="switch" aria-hidden="true"></span>
              <span>{{ type() === 'EXPENSE' ? 'Já foi pago' : 'Já foi recebido' }}</span>
            </label>
          }

          @if (isOccurrence) {
            <p class="field-hint repeat-hint">
              <mat-icon aria-hidden="true">event_repeat</mat-icon>
              <span>Este lançamento se repete todo mês. Editar aqui muda só este mês; para mudar os próximos, use <strong>Repetições</strong>.</span>
            </p>
          }

          @if (canRepeat()) {
            @if (!editsRecurring) {
              <label class="toggle">
                <input type="checkbox" [checked]="repeat()" (change)="repeat.set(checked($event))">
                <span class="switch" aria-hidden="true"></span>
                <span>Repetir todo mês</span>
              </label>
            }
            @if (repeat()) {
              <p class="field-hint repeat-hint">
                <mat-icon aria-hidden="true">event_repeat</mat-icon>
                <span>
                  Todo dia <strong>{{ repeatDay() }}</strong>{{ repeatDay() > 28 ? ' (ou o último dia, nos meses mais curtos)' : '' }}, a {{ type() === 'EXPENSE' ? 'pagar' : 'receber' }}.
                  O app lança este mês e {{ choosesMonth() && previousMonth() ? 'os dois próximos' : 'o próximo' }}; os seguintes entram quando o mês chegar.
                  @if (editsRecurring) { Vale para as próximas ainda a {{ type() === 'EXPENSE' ? 'pagar' : 'receber' }}; as já pagas e as editadas à mão ficam como estão. }
                </span>
              </p>
              <div class="field">
                <label id="txEndLabel" for="txEnd">Até</label>
                <nexo-select inputId="txEnd" ariaLabelledBy="txEndLabel txEnd" [options]="endOptions()" [value]="endMonth()"
                             (valueChange)="endMonth.set($any($event))" />
              </div>
              @if (repeatError()) {
                <p class="field-error" role="alert">{{ repeatError() }}</p>
              }
            }
          }

          @if (saveError()) {
            <p class="save-error" role="alert">{{ saveError() }}</p>
          }

          <footer class="sheet-footer">
            <button mat-flat-button type="submit" class="submit-btn" [class.income]="type() === 'INCOME' || refundMode()" [disabled]="saving()">
              @if (saving()) {
                <mat-spinner diameter="18"></mat-spinner>
              }
              {{ isEdit || editsRecurring ? 'Salvar alterações' : refundMode() ? 'Lançar estorno' : repeat() ? 'Salvar repetição' : plans() ? 'Planejar despesa' : type() === 'EXPENSE' ? 'Lançar despesa' : 'Lançar receita' }}
            </button>
          </footer>
        </form>
      }
    </div>
  `,
  styles: [`
    :host { display: block; }
    .sheet {
      display: flex; flex-direction: column; gap: 1.1rem; padding: 1.5rem;
      background: var(--nexo-surface); color: var(--nexo-text-primary); font-family: var(--nexo-font-family);
      box-sizing: border-box; max-height: 90dvh; overflow-y: auto;
    }
    .sheet-header { display: flex; align-items: center; gap: 0.75rem; }
    .sheet-heading { flex: 1; min-width: 0; }
    .sheet-title { margin: 0; font-size: 1.2rem; font-weight: 700; }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0;
      width: 36px; height: 36px; border-radius: var(--nexo-radius-full);
      border: none; background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }

    /* Etapa 1 */
    .type-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; }
    .type-card {
      display: flex; flex-direction: column; align-items: flex-start; gap: 0.35rem;
      padding: 1rem; min-height: 132px; font: inherit; color: inherit; text-align: left; cursor: pointer;
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-lg);
      transition: border-color var(--nexo-transition-fast), transform var(--nexo-transition-fast);
    }
    .type-card:active { transform: scale(0.98); }
    .type-card:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .type-card.expense:hover { border-color: var(--nexo-danger); }
    .type-card.income:hover { border-color: var(--nexo-primary); }
    .type-card.wide { grid-column: 1 / -1; flex-direction: row; align-items: center; gap: 0.85rem; min-height: 0; }
    .type-card.wide .type-icon { margin-bottom: 0; flex-shrink: 0; }
    .type-card.wide .type-text { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
    .type-card.transfer .type-icon { color: var(--nexo-info-text); background: var(--nexo-info-bg); }
    .type-card.transfer:hover { border-color: var(--nexo-info); }
    .type-icon {
      display: inline-flex; align-items: center; justify-content: center;
      width: 44px; height: 44px; margin-bottom: auto; border-radius: var(--nexo-radius-md);
    }
    .expense .type-icon { color: var(--nexo-danger-text); background: var(--nexo-danger-bg); }
    .income .type-icon { color: var(--nexo-primary-text); background: var(--nexo-success-bg); }
    .type-label { font-weight: 700; font-size: 1.05rem; }
    .type-description { font-size: 0.8rem; color: var(--nexo-text-muted); }

    /* Etapa 2 */
    .details { display: flex; flex-direction: column; gap: 1rem; }
    .amount {
      display: flex; align-items: baseline; gap: 0.4rem; padding: 0.5rem 0 0.75rem;
      border-bottom: 2px solid var(--nexo-danger); color: var(--nexo-danger-text);
    }
    .amount.income { border-color: var(--nexo-primary); color: var(--nexo-primary-text); }
    .currency { font-size: 1.4rem; font-weight: 700; }
    .amount input {
      flex: 1; min-width: 0; border: none; outline: none; background: transparent;
      font: inherit; font-size: 2.4rem; font-weight: 800; color: var(--nexo-text-primary); letter-spacing: -0.02em;
    }
    .amount input::placeholder { color: var(--nexo-text-muted); }
    .field { display: flex; flex-direction: column; gap: 0.4rem; }
    .field label, .label { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .optional { font-weight: 400; color: var(--nexo-text-muted); }
    .input {
      width: 100%; box-sizing: border-box; padding: 0.8rem 0.9rem; font: inherit; font-size: 1rem;
      color: var(--nexo-text-primary); background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md);
    }
    .input:focus { outline: none; border-color: var(--nexo-primary); box-shadow: 0 0 0 3px var(--nexo-primary-glow); }
    .input[aria-invalid="true"] { border-color: var(--nexo-danger); }
    .field-error { margin: -0.25rem 0 0; font-size: 0.8rem; color: var(--nexo-danger-text); }
    .field-hint { margin: 0; font-size: 0.8rem; color: var(--nexo-text-muted); }
    .month-field { margin: 0; padding: 0; border: none; min-width: 0; }
    .month-field legend { padding: 0; margin-bottom: 0.4rem; font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .month-options { display: grid; grid-template-columns: 1fr 1fr; gap: 0.5rem; }
    .field .month-option { position: relative; cursor: pointer; }
    .month-option input { position: absolute; opacity: 0; pointer-events: none; }
    .month-option span {
      display: flex; align-items: center; justify-content: center; min-height: 44px; padding: 0 0.75rem; box-sizing: border-box;
      font-size: 0.95rem; color: var(--nexo-text-primary); background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md);
      transition: border-color var(--nexo-transition-fast), background var(--nexo-transition-fast);
    }
    .month-option:hover span { border-color: var(--nexo-primary); }
    .month-option input:checked + span { border-color: var(--nexo-primary); background: var(--nexo-success-bg); color: var(--nexo-primary-text); font-weight: 700; }
    .month-option input:focus-visible + span { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .no-category {
      display: flex; align-items: center; justify-content: space-between; gap: 0.75rem; flex-wrap: wrap;
      padding: 0.8rem 0.9rem; border-radius: var(--nexo-radius-md); background: var(--nexo-warning-bg);
    }
    .no-category p { margin: 0; font-size: 0.9rem; }
    .link-btn {
      padding: 0.45rem 0.8rem; border-radius: var(--nexo-radius-md); border: none; cursor: pointer;
      font: inherit; font-weight: 700; font-size: 0.88rem; color: #fff; background: var(--nexo-primary-fill);
    }
    .invoice {
      display: flex; gap: 0.6rem; align-items: flex-start; padding: 0.8rem 0.9rem;
      border-radius: var(--nexo-radius-md); background: var(--nexo-info-bg); color: var(--nexo-text-primary);
    }
    .invoice mat-icon { color: var(--nexo-info-text); flex-shrink: 0; }
    .invoice p { margin: 0; font-size: 0.88rem; line-height: 1.45; }
    .repeat-hint { display: flex; align-items: flex-start; gap: 6px; margin: -0.25rem 0 0; line-height: 1.4; }
    .repeat-hint mat-icon { font-size: 18px; width: 18px; height: 18px; flex-shrink: 0; color: var(--nexo-primary-text); }
    .toggle { display: flex; align-items: center; gap: 0.75rem; cursor: pointer; font-weight: 600; font-size: 0.95rem; }
    .toggle input { position: absolute; opacity: 0; pointer-events: none; }
    .switch {
      position: relative; width: 44px; height: 26px; flex-shrink: 0; border-radius: 999px;
      background: var(--nexo-border); transition: background var(--nexo-transition-fast);
    }
    .switch::after {
      content: ''; position: absolute; top: 3px; left: 3px; width: 20px; height: 20px; border-radius: 50%;
      background: #fff; transition: transform var(--nexo-transition-fast);
    }
    .toggle input:checked + .switch { background: var(--nexo-primary); }
    .toggle input:checked + .switch::after { transform: translateX(18px); }
    .toggle input:focus-visible + .switch { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .save-error { margin: 0; padding: 0.7rem 0.9rem; border-radius: var(--nexo-radius-md); font-size: 0.88rem; color: var(--nexo-danger-text); background: var(--nexo-danger-bg); }
    .sheet-footer { display: flex; }
    .submit-btn {
      flex: 1; min-height: 50px; border-radius: var(--nexo-radius-md) !important; font-weight: 700;
      background: var(--nexo-danger-fill) !important; color: #fff !important;
    }
    .submit-btn.income { background: var(--nexo-primary-fill) !important; }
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
export class TransactionFormDialogComponent implements OnInit {
  readonly data = inject<TransactionFormDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<TransactionFormDialogComponent>);
  private readonly transactionService = inject(TransactionService);
  private readonly categoryService = inject(CategoryService);
  private readonly creditCardService = inject(CreditCardService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly recurringService = inject(RecurringTransactionService);
  private readonly injector = inject(Injector);
  private readonly amountInput = viewChild<ElementRef<HTMLInputElement>>('amountInput');

  readonly isEdit = !!this.data.transaction;
  readonly descriptionMax = DESCRIPTION_MAX;
  readonly today = isoDate(0);

  private readonly initial = this.data.transaction;
  /** Repetição sendo editada (#125). */
  private readonly recurring = this.data.recurring;
  readonly editsRecurring = !!this.recurring;
  /** Ocorrência de uma repetição: editar aqui muda só este mês. */
  readonly isOccurrence = this.initial?.recurringTransactionId != null;
  readonly step = signal<Step>(this.initial || this.recurring || this.data.type ? 'details' : 'type');
  readonly type = signal<TransactionType>(this.initial?.type ?? this.recurring?.type ?? this.data.type ?? 'EXPENSE');
  /** Parcela de compra parcelada: o formulário edita a compra inteira (total e data da compra). */
  readonly editsInstallments = this.initial?.installmentPurchaseId != null;
  readonly amountText = signal(this.initial
    ? formatMoneyInput(this.editsInstallments ? this.initial.installmentTotalAmount : this.initial.amount)
    : this.recurring ? formatMoneyInput(this.recurring.amount) : '');
  readonly description = signal(this.initial?.description ?? this.recurring?.description ?? '');
  readonly date = signal((this.editsInstallments ? this.initial?.installmentPurchaseDate : this.initial?.referenceDate)
    ?? this.recurring?.nextDate ?? this.today);
  readonly installments = signal<number>(this.initial?.installmentCount ?? 1);
  readonly categoryId = signal<number | null>(this.initial?.categoryId ?? this.recurring?.categoryId ?? null);
  readonly subcategoryId = signal<number | null>(this.initial?.subcategoryId ?? this.recurring?.subcategoryId ?? null);
  readonly accountId = signal<number | null>(this.initial?.financialAccountId ?? this.recurring?.financialAccountId ?? this.data.cardAccountId ?? null);
  /** Repetir todo mês (#125): só ao criar um lançamento comum (sem parcelas nem estorno), ou ao editar uma repetição. */
  readonly repeat = signal(this.editsRecurring);
  readonly endMonth = signal<string | null>(this.recurring?.endMonth ?? null);
  /** Aberto pelo cartão: a escolha é Despesa ou Estorno (#116). */
  readonly fromCard = this.data.cardAccountId != null;
  /** Estorno avulso: desconta da fatura e libera o teto da categoria. */
  readonly refundMode = signal(!!this.initial?.refund && this.initial?.refundOfId == null);
  readonly paid = signal(this.initial ? this.initial.status === 'PAID' : true);
  /** Gasto planejado no cartão (#187): conta no teto, fora da fatura e do limite. */
  readonly planned = signal(this.initial?.planned ?? this.recurring?.planned ?? false);
  private paidTouched = false;
  /** Conta no mês anterior ao da data: o salário de janeiro paga dezembro (#168); o wifi que vence em janeiro é de dezembro (#178). */
  readonly previousMonth = signal(this.initial
    ? countsInAnotherMonth(this.initial)
    : this.recurring?.countsForPreviousMonth ?? false);

  readonly subcategories = signal<Subcategory[]>([]);
  readonly cycle = signal<BillingCycle | null>(null);
  readonly cycleMissing = signal(false);
  readonly saving = signal(false);
  readonly submitted = signal(false);
  readonly saveError = signal<string | null>(null);

  private readonly cycleRequests = new Subject<{ accountId: number; date: string }>();

  readonly amountValue = computed(() => {
    const value = parseMoney(this.amountText());
    return value && value > 0 ? value : null;
  });

  readonly categoriesOfType = computed(() =>
    this.data.categories
      .filter(category => category.type === this.type()
        && (category.active || category.id === (this.initial?.categoryId ?? this.recurring?.categoryId)))
      .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
  );

  /** Cartão de crédito só faz sentido para despesas; estorno só no cartão. */
  readonly accountsForType = computed(() =>
    this.data.accounts.filter(account =>
      (account.active || account.id === (this.initial?.financialAccountId ?? this.recurring?.financialAccountId)) &&
      (this.type() === 'EXPENSE' || account.type !== 'CREDIT_CARD') &&
      (!this.refundMode() || account.type === 'CREDIT_CARD')
    )
  );

  /** Entradas e despesas fora do cartão: a pessoa escolhe o mês. No cartão, vale o da fatura. */
  readonly choosesMonth = computed(() => this.type() === 'INCOME' || (!this.isCard() && !this.refundMode()));
  /** Conta ainda não paga: a data é o vencimento (#178). */
  readonly dateLabel = computed(() =>
    this.type() === 'EXPENSE' && this.choosesMonth() && (this.repeat() || !this.paid()) ? 'Vencimento' : 'Data');

  readonly canRepeat = computed(() => !this.isEdit && !this.refundMode() && this.installments() === 1);
  readonly repeatDay = computed(() => Number(this.date().slice(8, 10)));
  /** Mês em que conta: o da data ou o anterior. */
  private readonly planningMonth = computed(() => addMonths(this.date().slice(0, 7), this.previousMonth() ? -1 : 0));
  readonly monthOptions = computed(() => {
    const month = this.date().slice(0, 7);
    return [
      { previous: true, label: this.repeat() ? 'Mês anterior' : capitalize(monthName(addMonths(month, -1))) },
      { previous: false, label: this.repeat() ? 'Mesmo mês' : capitalize(monthName(month)) }
    ];
  });
  readonly previousMonthHint = computed(() => {
    const day = dayMonth(this.date());
    const month = monthName(this.planningMonth());
    if (this.type() === 'EXPENSE') {
      return this.repeat() ? `Ex.: o que vence em ${day} usa o teto de ${month}.` : `Usa o teto de ${month}, mesmo com a data em ${day}.`;
    }
    return this.repeat()
      ? `Ex.: o que cai em ${day} conta para ${month}.`
      : `Entra no planejamento de ${month}, mesmo caindo em ${day}.`;
  });
  readonly endOptions = computed<SelectOption<string | null>[]>(() => {
    const start = this.recurring?.startMonth && this.recurring.startMonth > this.today.slice(0, 7)
      ? this.recurring.startMonth : this.date().slice(0, 7);
    const first = start < this.today.slice(0, 7) ? this.today.slice(0, 7) : start;
    return [
      { value: null, label: 'Sem fim', icon: 'all_inclusive' },
      ...Array.from({ length: 24 }, (_, i) => {
        const month = addMonths(first, i);
        return { value: month, label: monthLabel(month), icon: 'event' };
      })
    ];
  });
  readonly repeatError = computed(() => {
    if (!this.submitted() || !this.repeat() || this.editsRecurring) return null;
    if (this.date().slice(0, 7) < this.today.slice(0, 7)) return 'Para repetir, escolha uma data deste mês em diante.';
    return null;
  });

  readonly refundError = computed(() => {
    if (!this.submitted() || !this.refundMode()) return null;
    if (!this.isCard()) return 'Escolha o cartão do estorno.';
    if (this.date() > this.today) return 'A data do estorno não pode ser no futuro.';
    return null;
  });

  readonly categoryOptions = computed<SelectOption<number>[]>(() =>
    this.categoriesOfType().map(category => ({
      value: category.id,
      label: category.name,
      icon: category.type === 'INCOME' ? 'trending_up' : 'trending_down'
    }))
  );

  readonly subcategoryOptions = computed<SelectOption<number | null>[]>(() => [
    { value: null, label: 'Nenhuma', icon: 'remove' },
    ...this.subcategories().map(sub => ({ value: sub.id, label: sub.name, icon: 'subdirectory_arrow_right' }))
  ]);

  readonly accountOptions = computed<SelectOption<number | null>[]>(() => [
    ...(this.refundMode() ? [] : [{ value: null, label: 'Sem conta', icon: 'block' }]),
    ...this.accountsForType().map(account => ({
      value: account.id,
      label: account.name,
      hint: account.institution,
      icon: accountTypeOption(account.type).icon
    }))
  ]);

  readonly selectedAccount = computed(() => this.data.accounts.find(account => account.id === this.accountId()) ?? null);
  readonly isCard = computed(() => this.type() === 'EXPENSE' && this.selectedAccount()?.type === 'CREDIT_CARD');
  /** Planejar vale para despesa à vista no cartão (#187): nem estorno, nem compra parcelada já lançada. */
  readonly canPlan = computed(() => this.isCard() && !this.refundMode() && this.initial?.installmentPurchaseId == null);
  readonly plans = computed(() => this.canPlan() && this.planned());

  /** À vista, 2x … 24x, com o valor de cada parcela. */
  readonly installmentOptions = computed<SelectOption<number>[]>(() => {
    const total = this.amountValue();
    return Array.from({ length: 24 }, (_, i) => i + 1).map(count => ({
      value: count,
      label: count === 1 ? 'À vista' : total ? `${count}x de ${formatCurrency(installmentValue(total, count))}` : `${count}x`,
      icon: count === 1 ? 'payments' : 'calendar_view_month'
    }));
  });

  readonly title = computed(() => {
    if (this.step() === 'type') return 'Novo lançamento';
    if (this.editsRecurring) return 'Editar repetição';
    if (this.refundMode()) return this.isEdit ? 'Editar estorno' : 'Novo estorno';
    if (this.isEdit) return this.type() === 'EXPENSE' ? 'Editar despesa' : 'Editar receita';
    return this.type() === 'EXPENSE' ? 'Nova despesa' : 'Nova receita';
  });

  ngOnInit(): void {
    this.cycleRequests.pipe(
      debounceTime(150),
      switchMap(({ accountId, date }) =>
        this.creditCardService.getCycleForPurchase(accountId, date).pipe(catchError(() => of(null)))
      ),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(cycle => {
      this.cycle.set(cycle);
      this.cycleMissing.set(!cycle);
    });

    if (this.categoryId()) this.loadSubcategories(this.categoryId()!);
    this.refreshCycle();
    if (this.step() === 'details') this.focusAmount();
  }

  /** Estorno: uma despesa ao contrário, no cartão escolhido (#116). */
  pickRefund(): void {
    this.refundMode.set(true);
    this.installments.set(1);
    this.pickType('EXPENSE', true);
  }

  pickType(type: TransactionType, refund = false): void {
    if (!refund) this.refundMode.set(false);
    if (type !== this.type()) {
      this.categoryId.set(null);
      this.subcategoryId.set(null);
      this.subcategories.set([]);
      if (type === 'INCOME' && this.selectedAccount()?.type === 'CREDIT_CARD') this.accountId.set(null);
    }
    this.type.set(type);
    this.suggestPaid();
    this.step.set('details');
    this.refreshCycle();
    this.focusAmount();
  }

  setDate(value: string): void {
    if (!value) return;
    this.date.set(value);
    this.suggestPaid();
    this.refreshCycle();
  }

  setPaid(paid: boolean): void {
    this.paidTouched = true;
    this.paid.set(paid);
  }

  /** Data futura ainda não foi recebida (#168) nem paga (#178): assim o saldo da conta não muda antes da hora. */
  private suggestPaid(): void {
    if (this.isEdit || this.paidTouched) return;
    this.paid.set(this.date() <= this.today);
  }

  pickCategory(value: string | number | null): void {
    const id = value ? Number(value) : null;
    this.categoryId.set(id);
    this.subcategoryId.set(null);
    this.subcategories.set([]);
    if (id) this.loadSubcategories(id);
  }

  pickSubcategory(value: string | number | null): void {
    this.subcategoryId.set(value ? Number(value) : null);
  }

  pickAccount(value: string | number | null): void {
    this.accountId.set(value ? Number(value) : null);
    this.refreshCycle();
  }

  readonly Number = Number;

  month(planningMonth: string): string {
    return monthName(planningMonth);
  }

  short(iso: string): string {
    return dayMonth(iso);
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement | HTMLSelectElement).value;
  }

  checked(event: Event): boolean {
    return (event.target as HTMLInputElement).checked;
  }

  setPlanned(value: boolean): void {
    this.planned.set(value);
    if (value) this.installments.set(1);
  }

  save(): void {
    this.submitted.set(true);
    this.saveError.set(null);
    const amount = this.amountValue();
    const description = this.description().trim();
    const categoryId = this.categoryId();
    if (!amount || !description || !categoryId || this.refundError() || this.repeatError() || this.saving()) return;

    if (this.repeat()) {
      this.saveRecurring(amount, capitalize(description), categoryId);
      return;
    }

    const card = this.isCard();
    const refund = this.refundMode();
    const status = refund ? 'PAID' : card ? 'PENDING' : this.paid() ? 'PAID' : 'PENDING';
    const request: TransactionRequest = {
      type: this.type(),
      description: capitalize(description),
      amount,
      referenceDate: this.date(),
      paymentDate: status === 'PAID' ? this.paymentDate() : null,
      categoryId,
      subcategoryId: this.subcategoryId(),
      financialAccountId: this.accountId(),
      paymentMethod: card ? 'CREDIT_CARD' : this.initial?.paymentMethod ?? null,
      status,
      installments: card && !refund ? (this.plans() ? 1 : this.installments()) : null,
      refund: refund || null,
      planned: this.plans(),
      ...(this.choosesMonth() ? { planningMonth: this.planningMonth() } : {})
    };

    this.saving.set(true);
    const call = this.initial
      ? this.transactionService.update(this.initial.id, request)
      : this.transactionService.create(request);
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

  /** Já estava pago e a data não mudou: mantém o dia do pagamento. */
  private paymentDate(): string {
    const initial = this.initial;
    return initial?.status === 'PAID' && initial.paymentDate && initial.referenceDate === this.date()
      ? initial.paymentDate : paymentDateFor(this.date());
  }

  /** Salva a repetição; o formulário fecha com { recurring } para a lista recarregar o mês. */
  private saveRecurring(amount: number, description: string, categoryId: number): void {
    const request: RecurringTransactionRequest = {
      type: this.type(),
      description,
      amount,
      categoryId,
      subcategoryId: this.subcategoryId(),
      financialAccountId: this.accountId(),
      paymentMethod: this.isCard() ? 'CREDIT_CARD' : this.recurring?.paymentMethod ?? null,
      dayOfMonth: this.repeatDay(),
      startMonth: this.editsRecurring ? null : this.date().slice(0, 7),
      endMonth: this.endMonth(),
      countsForPreviousMonth: this.choosesMonth() && this.previousMonth(),
      planned: this.plans()
    };
    this.saving.set(true);
    const call = this.recurring
      ? this.recurringService.update(this.recurring.id, request)
      : this.recurringService.create(request);
    call.subscribe({
      next: recurring => {
        this.saving.set(false);
        this.dialogRef.close({ recurring });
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

  pickTransfer(): void {
    this.dialogRef.close(OPEN_TRANSFER);
  }

  goToCategories(): void {
    this.dialogRef.close(OPEN_CATEGORIES);
  }

  close(): void {
    if (!this.saving()) this.dialogRef.close();
  }

  private loadSubcategories(categoryId: number): void {
    this.categoryService.getSubcategories(categoryId).pipe(
      catchError(() => of([] as Subcategory[])),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(list => {
      if (this.categoryId() !== categoryId) return;
      this.subcategories.set(list.filter(sub => sub.active || sub.id === this.initial?.subcategoryId));
    });
  }

  private refreshCycle(): void {
    this.cycle.set(null);
    this.cycleMissing.set(false);
    const account = this.selectedAccount();
    if (this.isCard() && account) {
      this.cycleRequests.next({ accountId: account.id, date: this.date() });
    }
  }

  private focusAmount(): void {
    afterNextRender(() => this.amountInput()?.nativeElement.focus(), { injector: this.injector });
  }
}
