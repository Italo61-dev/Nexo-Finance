import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Observable, Subject, catchError, debounceTime, map, of, switchMap } from 'rxjs';
import { CreditCardService } from '../../core/services/credit-card.service';
import {
  BillingCycle,
  CARD_BANKS,
  CardSettingsPreview,
  CARD_COLORS,
  CardBank,
  CardColor,
  CardTheme,
  CreditCard,
  CreditCardRequest,
  NEUTRAL_CARD_THEME,
  cardBankOption
} from '../../core/models/credit-card.models';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import {
  capitalize,
  dayMonth,
  formatMoney,
  monthName,
  parseMoney,
  formatMoneyInput,
  weekdayDayMonth
} from '../../core/utils/date-format.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';

export interface CardWizardDialogData {
  /** Conta de cartão já existente (editar ou completar). Sem ela, cria conta e cartão juntos. */
  accountId?: number;
  /** Dados atuais do cartão, quando já existem. */
  card?: CreditCard;
  /** Apelido inicial (ex.: nome já digitado no formulário de conta). */
  initialName?: string;
  /** Veio da escolha do tipo de conta: na 1ª etapa, "voltar" retorna para lá. */
  fromTypePicker?: boolean;
}

/** Resultado do passo a passo quando a pessoa volta para a escolha do tipo de conta. */
export const CARD_WIZARD_BACK = 'CARD_WIZARD_BACK';

const STEPS = 4;
const DEFAULT_CLOSING_DAYS = 7;
const NICKNAME_MAX = 30;

@Component({
  selector: 'nexo-card-wizard-dialog',
  standalone: true,
  imports: [MoneyInputDirective, CommonModule, MatDialogModule, MatIconModule, MatProgressSpinnerModule],
  templateUrl: './card-wizard-dialog.component.html',
  styleUrl: './card-wizard-dialog.component.scss'
})
export class CardWizardDialogComponent implements OnInit {
  readonly data = inject<CardWizardDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<CardWizardDialogComponent>);
  private readonly creditCardService = inject(CreditCardService);
  private readonly destroyRef = inject(DestroyRef);

  readonly steps = Array.from({ length: STEPS }, (_, index) => index + 1);
  readonly days = Array.from({ length: 31 }, (_, index) => index + 1);
  readonly colorOptions = CARD_COLORS;
  readonly nicknameMax = NICKNAME_MAX;
  readonly isEdit = !!this.data.accountId;

  readonly step = signal(1);
  readonly query = signal('');
  readonly bank = signal<CardBank | null>(this.data.card?.bank ?? null);
  readonly otherBankName = signal(this.data.card?.bank === 'OTHER' ? this.data.card.bankName : '');
  readonly color = signal<CardColor>(this.data.card?.color ?? 'GREEN');
  readonly nickname = signal(this.data.card?.name ?? this.data.initialName ?? '');
  readonly lastFour = signal(this.data.card?.lastFourDigits ?? '');
  readonly limitText = signal(this.data.card ? formatMoneyInput(this.data.card.creditLimit) : '');
  readonly dueDay = signal<number | null>(this.data.card?.dueDay ?? null);
  readonly closingDays = signal(this.data.card?.closingDaysBeforeDue ?? DEFAULT_CLOSING_DAYS);

  readonly cycles = signal<BillingCycle[]>([]);
  /** Na edição, a fatura aberta tem movimento e fica com as datas atuais (#184). */
  readonly currentKept = signal(false);
  readonly cyclesError = signal<string | null>(null);
  readonly saving = signal(false);
  readonly saveError = signal<string | null>(null);
  private readonly cycleRequests = new Subject<{ dueDay: number | null; closing: number }>();

  readonly banks = computed(() => {
    const query = this.normalize(this.query().trim());
    return CARD_BANKS.filter(option => !query || this.normalize(option.name).includes(query));
  });

  readonly theme = computed<CardTheme & { name: string; logo: string | null }>(() => {
    const bank = this.bank();
    if (bank === 'OTHER') {
      const color = CARD_COLORS.find(option => option.value === this.color()) ?? CARD_COLORS[0];
      return { ...color, name: this.otherBankName().trim() || 'Outro banco', logo: null };
    }
    const option = cardBankOption(bank);
    return option
      ? { background: option.background, ink: option.ink, name: option.name, logo: option.logo }
      : { ...NEUTRAL_CARD_THEME, name: 'Seu banco', logo: null };
  });

  readonly limitValue = computed(() => parseMoney(this.limitText()));
  readonly limitLabel = computed(() => {
    const value = this.limitValue();
    return value && value > 0 ? formatMoney(value) : 'R$ —';
  });
  readonly maskedNumber = computed(() => `•••• ${(this.lastFour() + '••••').slice(0, 4)}`);
  readonly openCycle = computed(() => this.cycles()[0] ?? null);

  readonly canContinue = computed(() => {
    switch (this.step()) {
      case 1: return this.bank() !== null && (this.bank() !== 'OTHER' || this.otherBankName().trim().length > 0);
      case 2: return this.nickname().trim().length > 0 && /^\d{4}$/.test(this.lastFour()) && (this.limitValue() ?? 0) > 0;
      case 3: return this.dueDay() !== null && this.cycles().length > 0;
      default: return !this.saving();
    }
  });

  readonly nextLabel = computed(() => {
    if (this.step() < STEPS) return 'Continuar';
    return this.isEdit && this.data.card ? 'Salvar alterações' : 'Cadastrar cartão';
  });

  /** Aviso de que a fatura aberta continua com as datas de antes e o novo dia só vale na seguinte (#184). */
  readonly keptNotice = computed(() => {
    const [open, next] = this.cycles();
    const card = this.data.card;
    if (!this.currentKept() || !open || !next || !card) return null;
    if (this.dueDay() === card.dueDay && this.closingDays() === card.closingDaysBeforeDue) return null;
    if (this.dueDay() !== card.dueDay) {
      return `Sua fatura atual continua vencendo em ${dayMonth(open.dueDate)}. O dia ${this.dueDay()} vale a partir de ${monthName(next.dueDate)}.`;
    }
    return `Sua fatura atual continua fechando em ${dayMonth(open.closingDate)}. O novo fechamento vale a partir da fatura de ${monthName(next.dueDate)}.`;
  });

  readonly summary = computed(() => {
    const open = this.openCycle();
    return [
      { label: 'Banco', value: this.theme().name },
      { label: 'Apelido', value: this.nickname().trim() || '—' },
      { label: 'Final', value: this.lastFour() ? `•••• ${this.lastFour()}` : '—' },
      { label: 'Limite', value: this.limitLabel() },
      { label: 'Vencimento', value: this.dueDay() ? `Todo dia ${this.dueDay()}` : '—' },
      { label: 'Fechamento', value: `${this.closingDays()} ${this.closingDays() === 1 ? 'dia' : 'dias'} antes` },
      { label: 'Fatura aberta', value: open ? `Vence ${dayMonth(open.dueDate)}` : '—' }
    ];
  });

  constructor() {
    // As datas dos ciclos vêm sempre da API, que conhece dias úteis e feriados.
    this.cycleRequests
      .pipe(
        debounceTime(150),
        switchMap(({ dueDay, closing }) => {
          if (dueDay === null) return of<CardSettingsPreview | null>({ currentKept: false, cycles: [] });
          return this.preview(dueDay, closing).pipe(
            catchError(error => {
              this.cyclesError.set(resolveHttpErrorMessage(error, 'Não foi possível calcular as faturas.'));
              return of(null);
            })
          );
        }),
        takeUntilDestroyed(this.destroyRef)
      )
      .subscribe(preview => {
        if (preview === null) {
          this.cycles.set([]);
          this.currentKept.set(false);
          return;
        }
        this.cyclesError.set(null);
        this.cycles.set(preview.cycles);
        this.currentKept.set(preview.currentKept);
      });
  }

  /** Cartão já salvo: as datas que valem de verdade depois de salvar, olhando a fatura aberta (#184). */
  private preview(dueDay: number, closing: number): Observable<CardSettingsPreview> {
    if (this.data.accountId && this.data.card) {
      return this.creditCardService.previewSettings(this.data.accountId, dueDay, closing, 3);
    }
    return this.creditCardService.previewCycles(dueDay, closing, 3).pipe(map(cycles => ({ currentKept: false, cycles })));
  }

  ngOnInit(): void {
    this.requestCycles();
    this.dialogRef.disableClose = true;
    this.dialogRef.backdropClick().subscribe(() => this.close());
    this.dialogRef.keydownEvents().subscribe(event => {
      if (event.key === 'Escape') this.close();
    });
  }

  // ===== Etapa 1 =====
  pickBank(bank: CardBank): void {
    this.bank.set(bank);
  }

  onQuery(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
  }

  onOtherName(event: Event): void {
    this.otherBankName.set((event.target as HTMLInputElement).value);
  }

  // ===== Etapa 2 =====
  onNickname(event: Event): void {
    this.nickname.set((event.target as HTMLInputElement).value);
  }

  onLastFour(event: Event): void {
    const input = event.target as HTMLInputElement;
    const digits = input.value.replace(/\D/g, '').slice(0, 4);
    input.value = digits;
    this.lastFour.set(digits);
  }

  onLimit(event: Event): void {
    this.limitText.set((event.target as HTMLInputElement).value);
  }

  // ===== Etapa 3 =====
  pickDueDay(day: number): void {
    this.dueDay.set(day);
    this.requestCycles();
  }

  changeClosingDays(delta: number): void {
    this.closingDays.update(value => Math.min(25, Math.max(1, value + delta)));
    this.requestCycles();
  }

  private requestCycles(): void {
    this.cycleRequests.next({ dueDay: this.dueDay(), closing: this.closingDays() });
  }

  cycleTitle(cycle: BillingCycle, index: number): string {
    return `Fatura de ${monthName(cycle.dueDate)}${index === 0 ? ' (aberta)' : ''}`;
  }

  cycleRange(cycle: BillingCycle): string {
    return `${dayMonth(cycle.purchasesFrom)} a ${dayMonth(cycle.purchasesUntil)}`;
  }

  planningLabel(cycle: BillingCycle): string {
    return capitalize(monthName(cycle.planningMonth));
  }

  weekdayDate(iso: string): string {
    return weekdayDayMonth(iso);
  }

  shortDate(iso: string): string {
    return dayMonth(iso);
  }

  dayOf(iso: string): number {
    return Number(iso.split('-')[2]);
  }

  // ===== Navegação =====
  next(): void {
    if (!this.canContinue()) return;
    if (this.step() < STEPS) {
      this.step.update(value => value + 1);
      return;
    }
    this.save();
  }

  back(): void {
    if (this.step() > 1) {
      this.saveError.set(null);
      this.step.update(value => value - 1);
    } else if (this.data.fromTypePicker) {
      this.dialogRef.close(CARD_WIZARD_BACK);
    } else {
      this.close();
    }
  }

  showsBack(): boolean {
    return this.step() > 1 || !!this.data.fromTypePicker;
  }

  goTo(step: number): void {
    if (step < this.step()) this.step.set(step);
  }

  close(): void {
    if (!this.saving()) this.dialogRef.close();
  }

  private save(): void {
    const bank = this.bank();
    const limit = this.limitValue();
    const dueDay = this.dueDay();
    if (!bank || !limit || !dueDay) return;

    const request: CreditCardRequest = {
      name: this.nickname().trim(),
      bank,
      otherBankName: bank === 'OTHER' ? this.otherBankName().trim() : null,
      color: bank === 'OTHER' ? this.color() : null,
      lastFourDigits: this.lastFour(),
      creditLimit: limit,
      dueDay,
      closingDaysBeforeDue: this.closingDays()
    };

    this.saving.set(true);
    this.saveError.set(null);
    const call = this.data.accountId
      ? this.creditCardService.updateCard(this.data.accountId, request)
      : this.creditCardService.createCard(request);
    call.subscribe({
      next: card => {
        this.saving.set(false);
        this.dialogRef.close(card);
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

  private normalize(value: string): string {
    return value.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('pt-BR');
  }
}
