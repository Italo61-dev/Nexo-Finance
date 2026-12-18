import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';
import { OPEN_CATEGORIES, TransactionFormDialogComponent, TransactionFormDialogData } from './transaction-form-dialog.component';
import { TransactionService } from '../../core/services/transaction.service';
import { CategoryService } from '../../core/services/category.service';
import { CreditCardService } from '../../core/services/credit-card.service';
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
    TestBed.configureTestingModule({
      imports: [TransactionFormDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { categories: [food, salaryCat], accounts: [checking, card], ...data } },
        { provide: TransactionService, useValue: txSpy },
        { provide: CategoryService, useValue: categorySpy },
        { provide: CreditCardService, useValue: cardSpy }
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
    expect((fixture.nativeElement as HTMLElement).querySelectorAll('.type-card').length).toBe(2);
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
      categoryId: 1, subcategoryId: null, financialAccountId: 8, paymentMethod: null, status: 'PAID'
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
});
