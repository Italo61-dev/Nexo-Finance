import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';
import { OPEN_CATEGORIES, OPEN_TRANSFER, TransactionFormDialogComponent, TransactionFormDialogData } from './transaction-form-dialog.component';
import { TransactionService } from '../../core/services/transaction.service';
import { CategoryService } from '../../core/services/category.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { RecurringTransactionService } from '../../core/services/recurring-transaction.service';
import { RecurringTransaction } from '../../core/models/recurring-transaction.models';
import { Category } from '../../core/models/category.models';
import { FinancialAccount } from '../../core/models/account.models';
import { Transaction } from '../../core/models/transaction.models';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

describe('TransactionFormDialogComponent', () => {
  let fixture: ComponentFixture<TransactionFormDialogComponent>;
  let component: TransactionFormDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<TransactionFormDialogComponent>>;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let cardSpy: jasmine.SpyObj<CreditCardService>;
  let recurringSpy: jasmine.SpyObj<RecurringTransactionService>;
  const now = '2026-12-17T10:00:00';

  const food: Category = { id: 1, userId: null, name: 'Alimentação', type: 'EXPENSE', global: true, active: true, createdAt: now, updatedAt: now };
  const salaryCat: Category = { id: 2, userId: 1, name: 'Salário', type: 'INCOME', global: false, active: true, createdAt: now, updatedAt: now };
  const checking: FinancialAccount = { id: 8, userId: 1, name: 'Conta salário', institution: null, type: 'CHECKING', active: true, createdAt: now, updatedAt: now };
  const card: FinancialAccount = { id: 9, userId: 1, name: 'Roxinho', institution: 'Nubank', type: 'CREDIT_CARD', active: true, createdAt: now, updatedAt: now };
  const saved = { id: 99 } as Transaction;

  function setup(data: Partial<TransactionFormDialogData> = {}): void {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close']);
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['create', 'update']);
    txSpy.create.and.returnValue(of(saved));
    txSpy.update.and.returnValue(of(saved));
    const categorySpy = jasmine.createSpyObj<CategoryService>('CategoryService', ['getSubcategories']);
    categorySpy.getSubcategories.and.returnValue(of([]));
    cardSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getCycleForPurchase']);
    cardSpy.getCycleForPurchase.and.returnValue(of({
      purchasesFrom: '2026-11-28', purchasesUntil: '2026-12-27', closingDate: '2026-12-28', dueDate: '2027-01-04', planningMonth: '2026-12'
    }));
    recurringSpy = jasmine.createSpyObj<RecurringTransactionService>('RecurringTransactionService', ['create', 'update']);
    recurringSpy.create.and.returnValue(of({ id: 5, dayOfMonth: 20 } as RecurringTransaction));
    recurringSpy.update.and.returnValue(of({ id: 5, dayOfMonth: 20 } as RecurringTransaction));
    TestBed.configureTestingModule({
      imports: [TransactionFormDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { categories: [food, salaryCat], accounts: [checking, card], ...data } },
        { provide: TransactionService, useValue: txSpy },
        { provide: CategoryService, useValue: categorySpy },
        { provide: CreditCardService, useValue: cardSpy },
        { provide: RecurringTransactionService, useValue: recurringSpy }
      ]
    });
    fixture = TestBed.createComponent(TransactionFormDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  afterEach(() => jasmine.clock().uninstall());

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  function fill(): void {
    component.amountText.set('89,90');
    component.description.set('jantar');
    component.pickCategory('1');
  }

  it('começa perguntando despesa ou receita', () => {
    setup();
    expect(text()).toContain('Novo lançamento');
    expect((fixture.nativeElement as HTMLElement).querySelectorAll('.type-card').length).toBe(3);
  });

  it('"Transferência" fecha pedindo o formulário de transferência (#127)', () => {
    setup();
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.type-card.transfer')!.click();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(OPEN_TRANSFER);
  });

  it('aberto pelo cartão, não oferece transferência', () => {
    setup({ cardAccountId: 9 });
    expect((fixture.nativeElement as HTMLElement).querySelector('.type-card.transfer')).toBeNull();
  });

  it('só mostra categorias do tipo escolhido; receita não oferece cartão', () => {
    setup();
    component.pickType('INCOME');
    expect(component.categoriesOfType().map(c => c.name)).toEqual(['Salário']);
    expect(component.accountsForType().map(a => a.name)).toEqual(['Conta salário']);
  });

  it('não salva sem valor, descrição e categoria', () => {
    setup({ type: 'EXPENSE' });
    component.save();
    fixture.detectChanges();
    expect(txSpy.create).not.toHaveBeenCalled();
    expect(text()).toContain('Informe um valor maior que zero.');
    expect(text()).toContain('Escolha uma categoria.');
  });

  it('lança despesa paga hoje com o valor em reais', () => {
    setup({ type: 'EXPENSE' });
    fill();
    component.pickAccount('8');
    component.save();
    expect(txSpy.create).toHaveBeenCalledWith({
      type: 'EXPENSE', description: 'Jantar', amount: 89.9, referenceDate: '2026-12-17', paymentDate: '2026-12-17',
      categoryId: 1, subcategoryId: null, financialAccountId: 8, paymentMethod: null, status: 'PAID', installments: null, refund: null,
      planned: false, planningMonth: '2026-12'
    });
    expect(dialogRefSpy.close).toHaveBeenCalledWith(saved);
  });

  it('no cartão, mostra a fatura e salva como pendente no crédito', () => {
    setup({ type: 'EXPENSE' });
    fill();
    component.pickAccount('9');
    jasmine.clock().tick(200);
    fixture.detectChanges();
    expect(cardSpy.getCycleForPurchase).toHaveBeenCalledWith(9, '2026-12-17');
    expect(text()).toContain('fatura de dezembro');
    expect(text()).toContain('vence 04/01');
    component.setDate('2026-12-16');
    jasmine.clock().tick(200);
    expect(cardSpy.getCycleForPurchase).toHaveBeenCalledWith(9, '2026-12-16');
    component.save();
    expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ status: 'PENDING', paymentMethod: 'CREDIT_CARD', paymentDate: null }));
  });

  describe('gasto planejado (#187)', () => {
    it('no cartão, marcar "Planejado" salva à vista e avisa que só reserva no teto', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.pickAccount('9');
      component.installments.set(3);
      component.setPlanned(true);
      jasmine.clock().tick(200);
      fixture.detectChanges();
      expect(text()).toContain('Planejado (ainda não comprei)');
      expect(text()).toContain('sem entrar na fatura nem usar o limite');
      expect(text()).not.toContain('Parcelas');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ planned: true, installments: 1, status: 'PENDING' }));
    });

    it('fora do cartão, não oferece "Planejado"', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.pickAccount('8');
      fixture.detectChanges();
      expect(text()).not.toContain('Planejado (ainda não comprei)');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ planned: false }));
    });

    it('planejado todo mês vira repetição planejada', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.pickAccount('9');
      component.setPlanned(true);
      component.repeat.set(true);
      component.save();
      expect(recurringSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ planned: true, financialAccountId: 9 }));
    });
  });

  it('sem categoria de receita, oferece criar uma', () => {
    setup({ type: 'INCOME', categories: [food] });
    expect(text()).toContain('Você ainda não tem categoria de receita.');
    component.goToCategories();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(OPEN_CATEGORIES);
  });

  it('ao editar, vem preenchido e salva no mesmo lançamento', () => {
    const existing = {
      id: 5, type: 'EXPENSE', description: 'Aluguel', amount: 1800, referenceDate: '2026-12-10', paymentDate: '2026-12-10',
      categoryId: 1, subcategoryId: null, financialAccountId: 8, paymentMethod: 'PIX', status: 'PAID'
    } as Transaction;
    setup({ transaction: existing });
    expect(text()).toContain('Editar despesa');
    expect(component.amountText()).toBe('1.800,00');
    component.save();
    expect(txSpy.update).toHaveBeenCalledWith(5, jasmine.objectContaining({ amount: 1800, paymentMethod: 'PIX', status: 'PAID' }));
  });

  it('mostra o erro da API e fecha quando a sessão expira', () => {
    setup({ type: 'EXPENSE' });
    fill();
    txSpy.create.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { status: 400, message: 'Não é permitido vincular lançamento a uma categoria desativada.' } })));
    component.save();
    fixture.detectChanges();
    expect(text()).toContain('categoria desativada');
    txSpy.create.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.save();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(DIALOG_UNAUTHORIZED);
  });

  describe('compra parcelada (#112)', () => {
    it('no cartão, oferece parcelas com o valor de cada uma e envia o número de parcelas', () => {
      setup({ type: 'EXPENSE' });
      component.amountText.set('1.200,00');
      component.description.set('tv');
      component.pickCategory('1');
      component.pickAccount(9);
      jasmine.clock().tick(200);
      component.installments.set(3);
      fixture.detectChanges();
      expect(component.installmentOptions()[2].label).toBe('3x de R$\u00a0400,00');
      expect(text()).toContain('A 1ª parcela entra na fatura de dezembro');
      expect(text()).toContain('as outras 2 nas faturas seguintes');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ amount: 1200, installments: 3, financialAccountId: 9 }));
    });

    it('fora do cartão não envia parcelas', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.installments.set(3);
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ installments: null }));
    });

    it('ao editar uma parcela, edita a compra inteira: total, data da compra e parcelas', () => {
      const parcel = {
        id: 31, type: 'EXPENSE', description: 'TV', amount: 400, referenceDate: '2027-01-10', planningMonth: '2027-01',
        categoryId: 1, subcategoryId: null, financialAccountId: 9, paymentMethod: 'CREDIT_CARD', status: 'PENDING',
        installmentPurchaseId: 5, installmentNumber: 2, installmentCount: 3, installmentTotalAmount: 1200, installmentPurchaseDate: '2026-12-10'
      } as Transaction;
      setup({ transaction: parcel });
      fixture.detectChanges();
      expect(component.amountText()).toBe('1.200,00');
      expect(component.date()).toBe('2026-12-10');
      expect(component.installments()).toBe(3);
      expect(text()).toContain('Vale para a compra inteira');
      component.save();
      expect(txSpy.update).toHaveBeenCalledWith(31, jasmine.objectContaining({ amount: 1200, referenceDate: '2026-12-10', installments: 3 }));
    });
  });

  describe('lançar pelo cartão (#116)', () => {
    it('aberto pelo cartão, oferece Despesa ou Estorno e já vem com o cartão', () => {
      setup({ cardAccountId: 9 });
      expect(text()).toContain('Estorno');
      expect(text()).not.toContain('Receita');
      expect(component.accountId()).toBe(9);
    });

    it('estorno avulso salva como estorno pago no cartão, sem parcelas', () => {
      setup({ cardAccountId: 9 });
      component.pickRefund();
      fixture.detectChanges();
      expect(component.title()).toBe('Novo estorno');
      component.amountText.set('50,00');
      component.description.set('devolução do fone');
      component.pickCategory('1');
      jasmine.clock().tick(200);
      fixture.detectChanges();
      expect(text()).toContain('Volta como crédito na fatura de dezembro');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({
        type: 'EXPENSE', amount: 50, financialAccountId: 9, status: 'PAID', refund: true, installments: null
      }));
    });

    it('estorno não pode ter data futura', () => {
      setup({ cardAccountId: 9 });
      component.pickRefund();
      component.amountText.set('50,00');
      component.description.set('devolução');
      component.pickCategory('1');
      component.setDate('2026-12-20');
      component.save();
      expect(txSpy.create).not.toHaveBeenCalled();
      expect(component.refundError()).toBe('A data do estorno não pode ser no futuro.');
    });
  });

  describe('repetir todo mês (#125)', () => {
    it('salva a repetição com o dia da data e o mês de início, sem criar lançamento avulso', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.date.set('2026-12-20');
      component.repeat.set(true);
      component.endMonth.set('2027-06');
      fixture.detectChanges();
      expect(text()).toContain('Todo dia 20');
      expect(text()).not.toContain('Já foi pago');
      component.save();
      expect(txSpy.create).not.toHaveBeenCalled();
      expect(recurringSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({
        type: 'EXPENSE', description: 'Jantar', amount: 89.9, categoryId: 1, dayOfMonth: 20, startMonth: '2026-12', endMonth: '2027-06'
      }));
      expect(dialogRefSpy.close).toHaveBeenCalledWith({ recurring: jasmine.objectContaining({ id: 5 }) });
    });

    it('não repete com data em mês passado', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.date.set('2026-11-10');
      component.repeat.set(true);
      component.save();
      expect(recurringSpy.create).not.toHaveBeenCalled();
      expect(component.repeatError()).toContain('deste mês em diante');
    });

    it('não oferece repetir com parcelas, no estorno ou ao editar um lançamento', () => {
      setup({ type: 'EXPENSE' });
      component.pickAccount('9');
      component.installments.set(3);
      expect(component.canRepeat()).toBeFalse();
      TestBed.resetTestingModule();
      jasmine.clock().uninstall();
      setup({ transaction: { id: 3, type: 'EXPENSE', description: 'Luz', amount: 120, referenceDate: '2026-12-10', categoryId: 1, status: 'PENDING', recurringTransactionId: 4 } as Transaction });
      expect(component.canRepeat()).toBeFalse();
      expect(text()).toContain('Editar aqui muda só este mês');
    });

    it('edita a repetição: vem preenchida e salva sem mudar o mês de início', () => {
      const recurring: RecurringTransaction = {
        id: 5, type: 'EXPENSE', description: 'Aluguel', amount: 1500, categoryId: 1, categoryName: 'Alimentação',
        subcategoryId: null, subcategoryName: null, financialAccountId: 8, financialAccountName: 'Conta salário',
        paymentMethod: 'PIX', dayOfMonth: 5, startMonth: '2026-12', endMonth: null, nextDate: '2027-01-05'
      };
      setup({ recurring });
      expect(text()).toContain('Editar repetição');
      expect(text()).toContain('Todo dia 5');
      component.amountText.set('1.600,00');
      component.save();
      expect(recurringSpy.update).toHaveBeenCalledWith(5, jasmine.objectContaining({
        amount: 1600, dayOfMonth: 5, startMonth: null, financialAccountId: 8, paymentMethod: 'PIX'
      }));
    });
  });

  describe('mês em que a entrada conta (#168)', () => {
    const income = { id: 4, type: 'INCOME', description: 'Salário', amount: 5000, referenceDate: '2027-01-05', planningMonth: '2026-12', categoryId: 2, status: 'PENDING' } as Transaction;
    const labels = () => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.month-option')).map(e => e.textContent!.trim());

    it('vem no mês da data; escolher o anterior vale também na virada do ano e acompanha a data', () => {
      setup({ type: 'INCOME' });
      component.amountText.set('5.000,00');
      component.description.set('salário');
      component.pickCategory('2');
      component.setDate('2027-01-05');
      fixture.detectChanges();
      expect(labels()).toEqual(['Dezembro', 'Janeiro']);
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ referenceDate: '2027-01-05', planningMonth: '2027-01' }));

      (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('.month-option input')!.click();
      fixture.detectChanges();
      expect(text()).toContain('Entra no planejamento de dezembro, mesmo caindo em 05/01.');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ referenceDate: '2027-01-05', planningMonth: '2026-12' }));

      component.setDate('2027-02-05');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ referenceDate: '2027-02-05', planningMonth: '2027-01' }));
    });

    it('entrada com data futura vem como ainda não recebida, sem desfazer a escolha da pessoa', () => {
      setup({ type: 'INCOME' });
      expect(component.paid()).toBeTrue();
      component.setDate('2027-01-05');
      expect(component.paid()).toBeFalse();
      component.setPaid(true);
      component.setDate('2027-01-06');
      expect(component.paid()).toBeTrue();
    });

    it('ao editar, vem com o mês salvo e o mantém', () => {
      setup({ transaction: income });
      expect(component.previousMonth()).toBeTrue();
      component.save();
      expect(txSpy.update).toHaveBeenCalledWith(4, jasmine.objectContaining({ planningMonth: '2026-12' }));
    });

    it('na repetição, salva "mês anterior"', () => {
      setup({ type: 'INCOME' });
      component.amountText.set('5.000,00');
      component.description.set('salário');
      component.pickCategory('2');
      component.repeat.set(true);
      component.previousMonth.set(true);
      fixture.detectChanges();
      expect(labels()).toEqual(['Mês anterior', 'Mesmo mês']);
      component.save();
      expect(recurringSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ countsForPreviousMonth: true }));
    });
  });

  describe('boleto com vencimento em um mês e teto em outro (#178)', () => {
    const wifi = {
      id: 9, type: 'EXPENSE', description: 'Wifi', amount: 100, referenceDate: '2027-01-10', planningMonth: '2026-12',
      categoryId: 1, status: 'PENDING', paymentMethod: null, paymentDate: null
    } as Transaction;
    const labels = () => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.month-option')).map(e => e.textContent!.trim());

    it('data futura vem a pagar, vira "Vencimento" e pode usar o teto do mês anterior', () => {
      setup({ type: 'EXPENSE' });
      expect(component.dateLabel()).toBe('Data');
      fill();
      component.setDate('2027-01-10');
      fixture.detectChanges();
      expect(component.paid()).toBeFalse();
      expect(text()).toContain('Vencimento');
      expect(text()).toContain('Conta no teto de');
      expect(labels()).toEqual(['Dezembro', 'Janeiro']);
      component.previousMonth.set(true);
      fixture.detectChanges();
      expect(text()).toContain('Usa o teto de dezembro, mesmo com a data em 10/01.');
      component.save();
      expect(txSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({
        referenceDate: '2027-01-10', planningMonth: '2026-12', status: 'PENDING', paymentDate: null
      }));
    });

    it('no cartão não oferece a escolha nem envia o mês', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.previousMonth.set(true);
      component.pickAccount('9');
      fixture.detectChanges();
      expect(labels()).toEqual([]);
      component.save();
      expect('planningMonth' in txSpy.create.calls.mostRecent().args[0]).toBeFalse();
    });

    it('ao editar, vem com o mês salvo; pagar antes do vencimento guarda o dia de hoje', () => {
      setup({ transaction: wifi });
      expect(component.previousMonth()).toBeTrue();
      component.setDate('2099-01-10');
      component.setPaid(true);
      component.save();
      expect(txSpy.update).toHaveBeenCalledWith(9, jasmine.objectContaining({ planningMonth: '2098-12', paymentDate: component.today }));
    });

    it('na repetição, salva "teto do mês anterior"', () => {
      setup({ type: 'EXPENSE' });
      fill();
      component.repeat.set(true);
      component.previousMonth.set(true);
      fixture.detectChanges();
      expect(component.dateLabel()).toBe('Vencimento');
      expect(labels()).toEqual(['Mês anterior', 'Mesmo mês']);
      component.save();
      expect(recurringSpy.create).toHaveBeenCalledWith(jasmine.objectContaining({ countsForPreviousMonth: true }));
    });
  });
});
