import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { of, throwError } from 'rxjs';
import { HomeComponent } from './home.component';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { FinancialAccount } from '../../core/models/account.models';
import { CreditCard } from '../../core/models/credit-card.models';

describe('HomeComponent', () => {
  let fixture: ComponentFixture<HomeComponent>;
  let component: HomeComponent;
  let accountSpy: jasmine.SpyObj<AccountService>;
  let cardSpy: jasmine.SpyObj<CreditCardService>;
  const now = '2026-12-17T10:00:00';

  const account = (id: number, name: string, type: FinancialAccount['type']): FinancialAccount =>
    ({ id, userId: 1, name, institution: null, type, active: true, createdAt: now, updatedAt: now });
  const card = (accountId: number, name: string, closing: string, due: string): CreditCard => ({
    accountId, name, bank: 'NUBANK', bankName: 'Nubank', color: null, lastFourDigits: '1234', creditLimit: 5000,
    dueDay: 10, closingDaysBeforeDue: 7, active: true, createdAt: now, updatedAt: now,
    openCycle: { purchasesFrom: '2026-12-01', purchasesUntil: closing, closingDate: closing, dueDate: due, planningMonth: '2026-12' }
  });

  function setup(accounts: FinancialAccount[], cards: CreditCard[]): void {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    accountSpy = jasmine.createSpyObj<AccountService>('AccountService', ['getAccounts']);
    cardSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getCards']);
    accountSpy.getAccounts.and.returnValue(of(accounts));
    cardSpy.getCards.and.returnValue(of(cards));
    TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AccountService, useValue: accountSpy },
        { provide: CreditCardService, useValue: cardSpy }
      ]
    });
    fixture = TestBed.createComponent(HomeComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  afterEach(() => jasmine.clock().uninstall());

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('sem nada na carteira, convida a adicionar', () => {
    setup([], []);
    expect(text()).toContain('Comece pela sua carteira');
    expect(text()).not.toContain('Próximas faturas');
  });

  it('lista faturas da que vence primeiro, com dias até o vencimento', () => {
    setup(
      [account(1, 'Roxinho', 'CREDIT_CARD'), account(2, 'Viagem', 'CREDIT_CARD')],
      [card(1, 'Roxinho', '2027-01-03', '2027-01-11'), card(2, 'Viagem', '2026-12-12', '2026-12-18')]
    );
    expect(component.invoices().map(i => i.card.name)).toEqual(['Viagem', 'Roxinho']);
    expect(component.invoices()[0].dueLabel).toBe('Vence amanhã');
    expect(component.invoices()[1].dueLabel).toBe('Vence em 25 dias');
    expect(text()).toContain('Fecha 12/12 · final 1234');
    expect(text().replace(/\s/g, ' ')).toContain('Limite total R$ 10.000');
  });

  it('resume a carteira por tipo e avisa quando não há cartão', () => {
    setup([account(1, 'Conta', 'CHECKING'), account(2, 'Poupança', 'SAVINGS'), account(3, 'Salário', 'CHECKING')], []);
    expect(component.walletSummary().map(s => [s.label, s.count])).toEqual([['Conta corrente', 2], ['Poupança', 1]]);
    expect(text()).toContain('3 itens ativos');
    expect(text()).toContain('Nenhum cartão de crédito');
  });

  it('mostra erro e permite tentar de novo', () => {
    setup([], []);
    accountSpy.getAccounts.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    component.load();
    fixture.detectChanges();
    expect(text()).toContain('Não foi possível carregar');
  });
});
