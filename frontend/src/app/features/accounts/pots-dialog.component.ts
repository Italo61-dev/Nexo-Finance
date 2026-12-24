import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { Observable } from 'rxjs';
import { FinancialAccount, Pot, PotMovement, PotMovementType, availableBalance, savedBalance } from '../../core/models/account.models';
import { PotService } from '../../core/services/pot.service';
import { dayMonth, formatCurrency, isoDate, parseMoney } from '../../core/utils/date-format.util';
import { isUnauthorized, resolveHttpErrorMessage } from '../../core/utils/http-error.util';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';
import { MoneyInputDirective } from '../../shared/directives/money-input.directive';
import { DatePickerComponent } from '../../shared/components/date-picker/date-picker.component';

export interface PotsDialogData {
  account: FinancialAccount;
  /** Abre direto neste cofrinho. */
  potId?: number;
  /** Chamado a cada mudança, para a Carteira acompanhar mesmo se a janela for fechada por fora. */
  onChange: (account: FinancialAccount) => void;
}

type View = 'list' | 'create' | 'pot' | 'move' | 'rename' | 'delete';

/** Cofrinhos de uma conta (#177): ver, criar, guardar, resgatar, renomear e excluir. */
@Component({
  selector: 'nexo-pots-dialog',
  standalone: true,
  imports: [MoneyInputDirective, DatePickerComponent, MatDialogModule, MatButtonModule, MatIconModule, MatProgressSpinnerModule],
  template: `
    <section class="sheet" aria-labelledby="potsTitle">
      <header class="sheet-header">
        @if (view() !== 'list') {
          <button type="button" class="icon-btn" (click)="back()" aria-label="Voltar"><mat-icon>arrow_back</mat-icon></button>
        }
        <div class="sheet-heading">
          <h2 class="sheet-title" id="potsTitle">{{ title() }}</h2>
          <p class="sheet-caption">{{ account().name }}</p>
        </div>
        <button type="button" class="icon-btn" (click)="close()" aria-label="Fechar"><mat-icon>close</mat-icon></button>
      </header>

      @switch (view()) {
        @case ('list') {
          <dl class="summary">
            <div><dt>Disponível</dt><dd [class.negative]="available() < 0">{{ money(available()) }}</dd></div>
            <div><dt>Guardado</dt><dd>{{ money(saved()) }}</dd></div>
          </dl>
          @if (pots().length > 0) {
            <ul class="pots" role="list">
              @for (pot of pots(); track pot.id) {
                <li>
                  <button type="button" class="pot" (click)="openPot(pot.id)">
                    <span class="pot-icon" aria-hidden="true"><mat-icon>savings</mat-icon></span>
                    <span class="pot-name">{{ pot.name }}</span>
                    <strong>{{ money(pot.balance) }}</strong>
                    <mat-icon class="chevron" aria-hidden="true">chevron_right</mat-icon>
                  </button>
                </li>
              }
            </ul>
          } @else {
            <p class="note">Separe parte do dinheiro desta conta para um objetivo, como viagem ou reserva. Não conta como gasto.</p>
          }
          <button mat-flat-button type="button" class="submit-btn" (click)="go('create')"><mat-icon>add</mat-icon>Novo cofrinho</button>
        }

        @case ('create') {
          <form class="form" (submit)="$event.preventDefault(); create()" novalidate>
            <div class="field">
              <label for="potName">Nome</label>
              <input id="potName" type="text" class="text-input" maxlength="60" placeholder="Ex.: Viagem, Reserva, IPVA" autocomplete="off"
                     [value]="name()" (input)="name.set(value($event))" [attr.aria-invalid]="!!nameError()">
              @if (nameError()) { <p class="field-error" role="alert">{{ nameError() }}</p> }
            </div>
            <div class="field">
              <label for="potInitial">Quanto já tem guardado? <span class="optional">(opcional)</span></label>
              <span class="amount">
                <span class="currency">R$</span>
                <input id="potInitial" type="text" nexoMoneyInput placeholder="0,00" autocomplete="off"
                       [value]="amountText()" (input)="amountText.set(value($event))">
              </span>
            </div>
            @if (amount()) {
              <fieldset class="field choice">
                <legend>Esse valor já está no saldo da conta no app?</legend>
                <label><input type="radio" name="potIncluded" [checked]="alreadyInBalance()" (change)="alreadyInBalance.set(true)"><span>Sim, separar do saldo</span></label>
                <label><input type="radio" name="potIncluded" [checked]="!alreadyInBalance()" (change)="alreadyInBalance.set(false)"><span>Não, somar ao saldo</span></label>
              </fieldset>
              <p class="note">Disponível na conta depois: <strong>{{ money(alreadyInBalance() ? available() - amount()! : available()) }}</strong></p>
            }
            @if (error()) { <p class="field-error" role="alert">{{ error() }}</p> }
            <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">
              @if (saving()) { <mat-spinner diameter="18"></mat-spinner> } Criar cofrinho
            </button>
          </form>
        }

        @case ('pot') {
          <p class="total"><span>Guardado</span><strong>{{ money(current()?.balance ?? 0) }}</strong></p>
          <div class="actions">
            <button mat-flat-button type="button" class="submit-btn" (click)="startMove('DEPOSIT')"><mat-icon>add</mat-icon>Guardar</button>
            <button mat-stroked-button type="button" class="other-btn" (click)="startMove('WITHDRAW')" [disabled]="(current()?.balance ?? 0) <= 0"><mat-icon>remove</mat-icon>Resgatar</button>
          </div>
          @if (movements().length > 0) {
            <h3 class="section-title">Últimos movimentos</h3>
            <ul class="history" role="list">
              @for (movement of movements(); track movement.id) {
                <li>
                  <span>{{ movement.type === 'DEPOSIT' ? 'Guardou' : 'Resgatou' }} <small>{{ day(movement.date) }}</small></span>
                  <strong [class.in]="movement.type === 'DEPOSIT'">{{ movement.type === 'DEPOSIT' ? '+' : '−' }} {{ money(movement.amount) }}</strong>
                </li>
              }
            </ul>
          }
          @if (error()) { <p class="field-error" role="alert">{{ error() }}</p> }
          <div class="links">
            <button type="button" class="link-btn" (click)="startRename()"><mat-icon aria-hidden="true">edit</mat-icon>Renomear</button>
            <button type="button" class="link-btn danger" (click)="go('delete')"><mat-icon aria-hidden="true">delete</mat-icon>Excluir</button>
          </div>
        }

        @case ('move') {
          <form class="form" (submit)="$event.preventDefault(); move()" novalidate>
            <div class="field">
              <label for="potAmount">Valor</label>
              <span class="amount">
                <span class="currency">R$</span>
                <input id="potAmount" type="text" nexoMoneyInput placeholder="0,00" autocomplete="off"
                       [value]="amountText()" (input)="amountText.set(value($event))" [attr.aria-invalid]="!!moveError()">
              </span>
              <p class="note">{{ moveType() === 'DEPOSIT' ? 'Disponível na conta: ' + money(available()) : 'No cofrinho: ' + money(current()?.balance ?? 0) }}</p>
              @if (moveError()) { <p class="field-error" role="alert">{{ moveError() }}</p> }
            </div>
            <div class="field">
              <span class="label" id="potDateLabel">Data</span>
              <nexo-date-picker inputId="potDate" ariaLabelledBy="potDateLabel potDate" [value]="date()" (valueChange)="date.set($event)" />
              @if (dateError()) { <p class="field-error" role="alert">{{ dateError() }}</p> }
            </div>
            @if (error()) { <p class="field-error" role="alert">{{ error() }}</p> }
            <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">
              @if (saving()) { <mat-spinner diameter="18"></mat-spinner> } {{ moveType() === 'DEPOSIT' ? 'Guardar' : 'Resgatar' }}
            </button>
          </form>
        }

        @case ('rename') {
          <form class="form" (submit)="$event.preventDefault(); rename()" novalidate>
            <div class="field">
              <label for="potNewName">Nome</label>
              <input id="potNewName" type="text" class="text-input" maxlength="60" autocomplete="off"
                     [value]="name()" (input)="name.set(value($event))" [attr.aria-invalid]="!!nameError()">
              @if (nameError()) { <p class="field-error" role="alert">{{ nameError() }}</p> }
            </div>
            @if (error()) { <p class="field-error" role="alert">{{ error() }}</p> }
            <button mat-flat-button type="submit" class="submit-btn" [disabled]="saving()">Salvar nome</button>
          </form>
        }

        @case ('delete') {
          <p class="question">
            @if ((current()?.balance ?? 0) > 0) {
              Os <strong>{{ money(current()!.balance) }}</strong> voltam para o disponível da conta.
            }
            O histórico deste cofrinho será apagado.
          </p>
          @if (error()) { <p class="field-error" role="alert">{{ error() }}</p> }
          <div class="actions">
            <button mat-stroked-button type="button" class="other-btn" (click)="back()">Cancelar</button>
            <button mat-flat-button type="button" class="submit-btn danger" (click)="remove()" [disabled]="saving()">Excluir</button>
          </div>
        }
      }
    </section>
  `,
  styles: [`
    :host { display: block; }
    .sheet {
      display: flex; flex-direction: column; gap: 1rem; padding: 1.25rem 1.25rem calc(1.5rem + env(safe-area-inset-bottom));
      background: var(--nexo-surface); color: var(--nexo-text-primary); font-family: var(--nexo-font-family); box-sizing: border-box;
    }
    .sheet-header { display: flex; align-items: flex-start; gap: 0.75rem; }
    .sheet-heading { flex: 1; min-width: 0; }
    .sheet-title { margin: 0; font-size: 1.1rem; font-weight: 700; overflow-wrap: anywhere; }
    .sheet-caption { margin: 2px 0 0; font-size: 0.82rem; color: var(--nexo-text-muted); overflow-wrap: anywhere; }
    .icon-btn {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; width: 40px; height: 40px;
      border: none; border-radius: var(--nexo-radius-full); background: transparent; color: var(--nexo-text-secondary); cursor: pointer;
    }
    .icon-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .icon-btn:focus-visible, .pot:focus-visible, .link-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 2px; }
    .summary { display: grid; grid-template-columns: 1fr 1fr; gap: 0.75rem; margin: 0; }
    .summary div { min-width: 0; padding: 0.75rem 0.9rem; border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md); }
    .summary dt { font-size: 0.8rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .summary dd { margin: 2px 0 0; font-size: 1.05rem; font-weight: 800; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
    .summary dd.negative { color: var(--nexo-danger-text); }
    .pots, .history { list-style: none; margin: 0; padding: 0; }
    .pots li + li, .history li + li { border-top: 1px solid var(--nexo-border-subtle); }
    .pot {
      display: flex; align-items: center; gap: 0.75rem; width: 100%; min-height: 56px; padding: 0; text-align: left;
      border: none; background: transparent; color: inherit; font: inherit; cursor: pointer;
    }
    .pot-icon {
      display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; width: 36px; height: 36px;
      border-radius: 10px; background: var(--nexo-success-bg); color: var(--nexo-primary-text);
    }
    .pot-name { flex: 1; min-width: 0; font-size: 0.95rem; font-weight: 600; overflow-wrap: anywhere; }
    .pot strong, .history strong { flex-shrink: 0; font-size: 0.95rem; font-variant-numeric: tabular-nums; }
    .chevron { flex-shrink: 0; color: var(--nexo-text-muted); }
    .form { display: flex; flex-direction: column; gap: 1rem; }
    .field { display: flex; flex-direction: column; gap: 0.4rem; min-width: 0; margin: 0; padding: 0; border: none; }
    .field > label, .label, .choice legend { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .choice legend { padding: 0; margin-bottom: 0.4rem; }
    .choice label { display: flex; align-items: center; gap: 0.6rem; min-height: 40px; font-size: 0.92rem; font-weight: 500; color: var(--nexo-text-primary); cursor: pointer; }
    .choice input { width: 18px; height: 18px; margin: 0; accent-color: var(--nexo-primary); }
    .optional { font-weight: 500; color: var(--nexo-text-muted); }
    .text-input {
      min-height: 46px; padding: 0 14px; font: inherit; font-size: 0.95rem; color: var(--nexo-text-primary);
      background: var(--nexo-surface-secondary); border: 1px solid var(--nexo-border); border-radius: var(--nexo-radius-md); box-sizing: border-box;
    }
    .text-input:focus { outline: none; border-color: var(--nexo-primary); }
    .amount { display: flex; align-items: baseline; gap: 0.4rem; padding: 0.2rem 0 0.5rem; border-bottom: 2px solid var(--nexo-primary); color: var(--nexo-primary-text); }
    .currency { font-size: 1.1rem; font-weight: 700; }
    .amount input { flex: 1; min-width: 0; border: none; outline: none; background: transparent; font: inherit; font-size: 1.7rem; font-weight: 800; color: var(--nexo-text-primary); }
    .note { margin: 0; font-size: 0.85rem; line-height: 1.45; color: var(--nexo-text-secondary); }
    .question { margin: 0; line-height: 1.5; }
    .field-error { margin: 0; font-size: 0.82rem; color: var(--nexo-danger-text); }
    .total { display: flex; flex-direction: column; gap: 2px; margin: 0; }
    .total span { font-size: 0.85rem; font-weight: 600; color: var(--nexo-text-secondary); }
    .total strong { font-size: 1.7rem; font-weight: 800; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
    .actions { display: grid; grid-template-columns: 1fr 1fr; gap: 0.6rem; }
    .submit-btn, .other-btn { min-height: 48px; border-radius: 999px !important; font-weight: 700; }
    .submit-btn { background: var(--nexo-primary-fill) !important; color: #fff !important; }
    .submit-btn.danger { background: var(--nexo-danger-fill) !important; }
    .submit-btn:disabled, .other-btn:disabled { opacity: 0.6; }
    .other-btn { color: var(--nexo-text-primary) !important; }
    .submit-btn mat-spinner { display: inline-block; margin-right: 0.5rem; vertical-align: middle; }
    .section-title { margin: 0.25rem 0 -0.5rem; font-size: 0.85rem; font-weight: 700; color: var(--nexo-text-muted); }
    .history li { display: flex; align-items: center; justify-content: space-between; gap: 0.75rem; min-height: 44px; font-size: 0.92rem; }
    .history small { margin-left: 4px; font-size: 0.8rem; color: var(--nexo-text-muted); }
    .history strong.in { color: var(--nexo-primary-text); }
    .links { display: flex; justify-content: space-between; gap: 0.5rem; }
    .link-btn {
      display: inline-flex; align-items: center; gap: 6px; min-height: 44px; padding: 0 8px; border: none; border-radius: 999px;
      background: transparent; color: var(--nexo-text-secondary); font: inherit; font-size: 0.88rem; font-weight: 600; cursor: pointer;
    }
    .link-btn mat-icon { font-size: 18px; width: 18px; height: 18px; }
    .link-btn.danger { color: var(--nexo-danger-text); }
  `]
})
export class PotsDialogComponent implements OnInit {
  private readonly data = inject<PotsDialogData>(MAT_DIALOG_DATA);
  private readonly dialogRef = inject(MatDialogRef<PotsDialogComponent>);
  private readonly potService = inject(PotService);
  private readonly today = isoDate(0);

  readonly account = signal(this.data.account);
  readonly view = signal<View>('list');
  readonly potId = signal<number | null>(null);
  readonly movements = signal<PotMovement[]>([]);
  readonly moveType = signal<PotMovementType>('DEPOSIT');

  readonly name = signal('');
  readonly amountText = signal('');
  readonly alreadyInBalance = signal(true);
  readonly date = signal(this.today);
  readonly submitted = signal(false);
  readonly saving = signal(false);
  readonly error = signal<string | null>(null);

  readonly pots = computed<Pot[]>(() => this.account().pots ?? []);
  readonly current = computed(() => this.pots().find(pot => pot.id === this.potId()) ?? null);
  readonly available = computed(() => availableBalance(this.account()));
  readonly saved = computed(() => savedBalance(this.account()));
  readonly amount = computed(() => {
    const value = parseMoney(this.amountText());
    return value && value > 0 ? value : null;
  });

  readonly title = computed(() => {
    switch (this.view()) {
      case 'list': return 'Cofrinhos';
      case 'create': return 'Novo cofrinho';
      case 'move': return `${this.moveType() === 'DEPOSIT' ? 'Guardar em' : 'Resgatar de'} ${this.current()?.name ?? ''}`;
      case 'rename': return 'Renomear cofrinho';
      case 'delete': return `Excluir "${this.current()?.name ?? ''}"?`;
      default: return this.current()?.name ?? '';
    }
  });

  readonly nameError = computed(() => this.submitted() && !this.name().trim() ? 'Dê um nome ao cofrinho.' : null);
  readonly dateError = computed(() => this.submitted() && this.date() > this.today ? 'A data não pode ser no futuro.' : null);
  readonly moveError = computed(() => {
    if (!this.submitted()) return null;
    const amount = this.amount();
    if (!amount) return 'Informe um valor maior que zero.';
    if (this.moveType() === 'WITHDRAW' && amount > Number(this.current()?.balance ?? 0)) return 'O cofrinho não tem esse valor.';
    if (this.moveType() === 'DEPOSIT' && amount > this.available()) {
      return 'A conta não tem esse valor disponível. Se o saldo estiver diferente do banco, ajuste o saldo antes.';
    }
    return null;
  });

  ngOnInit(): void {
    if (this.data.potId != null) this.openPot(this.data.potId);
  }

  go(view: View): void {
    this.submitted.set(false);
    this.error.set(null);
    this.name.set('');
    this.amountText.set('');
    this.alreadyInBalance.set(true);
    this.date.set(this.today);
    this.view.set(view);
  }

  back(): void {
    if (this.saving()) return;
    this.go(this.view() === 'create' || this.view() === 'pot' ? 'list' : 'pot');
  }

  openPot(id: number): void {
    this.potId.set(id);
    this.movements.set([]);
    this.go('pot');
    this.potService.getMovements(this.account().id, id).subscribe({
      next: movements => { if (this.potId() === id) this.movements.set(movements); },
      error: error => this.onError(error, 'Não foi possível carregar os movimentos.')
    });
  }

  startMove(type: PotMovementType): void {
    this.moveType.set(type);
    this.go('move');
  }

  startRename(): void {
    const name = this.current()?.name ?? '';
    this.go('rename');
    this.name.set(name);
  }

  create(): void {
    this.submitted.set(true);
    if (this.nameError()) return;
    this.run(this.potService.create(this.account().id, {
      name: this.name().trim(), initialAmount: this.amount(), alreadyInBalance: this.alreadyInBalance()
    }), () => this.go('list'));
  }

  move(): void {
    this.submitted.set(true);
    const potId = this.potId();
    if (potId === null || this.moveError() || this.dateError()) return;
    this.run(this.potService.move(this.account().id, potId, { type: this.moveType(), amount: this.amount()!, date: this.date() }),
      () => this.openPot(potId));
  }

  rename(): void {
    this.submitted.set(true);
    const potId = this.potId();
    if (potId === null || this.nameError()) return;
    this.run(this.potService.rename(this.account().id, potId, this.name().trim()), () => this.go('pot'));
  }

  remove(): void {
    const potId = this.potId();
    if (potId === null) return;
    this.run(this.potService.delete(this.account().id, potId), () => this.go('list'));
  }

  close(): void {
    this.dialogRef.close();
  }

  money(value: number): string {
    return formatCurrency(Number(value));
  }

  day(iso: string): string {
    return dayMonth(iso);
  }

  value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  private run(call: Observable<FinancialAccount>, done: () => void): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.error.set(null);
    call.subscribe({
      next: account => {
        this.saving.set(false);
        this.account.set(account);
        this.data.onChange(account);
        done();
      },
      error: error => {
        this.saving.set(false);
        this.onError(error);
      }
    });
  }

  private onError(error: unknown, fallback?: string): void {
    if (isUnauthorized(error)) {
      this.dialogRef.close(DIALOG_UNAUTHORIZED);
      return;
    }
    this.error.set(resolveHttpErrorMessage(error, fallback));
  }
}
