import { TestBed, ComponentFixture } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { RefundDialogComponent } from './refund-dialog.component';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction } from '../../core/models/transaction.models';
import { isoDate } from '../../core/utils/date-format.util';

describe('RefundDialogComponent', () => {
  let fixture: ComponentFixture<RefundDialogComponent>;
  let component: RefundDialogComponent;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let dialogRef: jasmine.SpyObj<MatDialogRef<RefundDialogComponent>>;
  const purchase = {
    id: 20, type: 'EXPENSE', description: 'Posto', amount: 10, refundedAmount: 3, referenceDate: '2026-06-10',
    planningMonth: '2026-06', categoryId: 1, financialAccountId: 9, status: 'PAID'
  } as Transaction;

  beforeEach(() => {
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['refund', 'refundOptions']);
    dialogRef = jasmine.createSpyObj('MatDialogRef', ['close']);
    TestBed.configureTestingModule({
      imports: [RefundDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MAT_DIALOG_DATA, useValue: { purchase } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: TransactionService, useValue: txSpy }
      ]
    });
    fixture = TestBed.createComponent(RefundDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('começa com o que ainda dá para estornar e a data de hoje', () => {
    expect(component.amountText()).toBe('7,00');
    expect(component.date()).toBe(isoDate(0));
    expect(text()).toContain('Tudo · R$ 7,00');
  });

  it('não deixa estornar mais que o disponível nem com data inválida', () => {
    component.amountText.set('8,00');
    component.date.set('2026-06-09');
    component.save();
    fixture.detectChanges();
    expect(txSpy.refund).not.toHaveBeenCalled();
    expect(text()).toContain('Ainda dá para estornar R$ 7,00');
    expect(text()).toContain('antes da data da compra');
  });

  it('salva e fecha com o estorno', () => {
    const saved = { ...purchase, id: 21, amount: 5, refundOfId: 20 } as Transaction;
    txSpy.refund.and.returnValue(of(saved));
    component.amountText.set('5,00');
    component.save();
    expect(txSpy.refund).toHaveBeenCalledWith(20, { amount: 5, refundDate: isoDate(0) });
    expect(dialogRef.close).toHaveBeenCalledWith({ refund: saved, parcels: 1 });
  });

  it('mostra o erro da API', () => {
    txSpy.refund.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { status: 400, message: 'Esta compra já foi estornada por inteiro.' } })));
    component.save();
    fixture.detectChanges();
    expect(text()).toContain('Esta compra já foi estornada por inteiro.');
  });
});

describe('RefundDialogComponent com compra parcelada (#183)', () => {
  let fixture: ComponentFixture<RefundDialogComponent>;
  let component: RefundDialogComponent;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let dialogRef: jasmine.SpyObj<MatDialogRef<RefundDialogComponent>>;
  const parcel = {
    id: 30, type: 'EXPENSE', description: 'Geladeira', amount: 100, refundedAmount: 0, referenceDate: '2099-08-10',
    planningMonth: '2099-08', categoryId: 1, financialAccountId: 9, status: 'PAID',
    installmentPurchaseId: 5, installmentNumber: 2, installmentCount: 3, installmentTotalAmount: 300, installmentPurchaseDate: '2026-06-10'
  } as Transaction;

  function create(options = { installment: 100, remaining: 200, remainingCount: 2, purchase: 300, purchaseCount: 3 }): void {
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['refund', 'refundOptions']);
    txSpy.refundOptions.and.returnValue(of(options));
    dialogRef = jasmine.createSpyObj('MatDialogRef', ['close']);
    TestBed.configureTestingModule({
      imports: [RefundDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MAT_DIALOG_DATA, useValue: { purchase: parcel } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: TransactionService, useValue: txSpy }
      ]
    });
    fixture = TestBed.createComponent(RefundDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('oferece só esta parcela, esta e as próximas e a compra inteira, começando pela compra inteira', () => {
    create();
    expect(txSpy.refundOptions).toHaveBeenCalledWith(30);
    const scopes = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.scope'))
      .map(el => el.textContent!.replace(/\s+/g, ' ').trim());
    expect(scopes).toEqual(['Só esta parcelaR$ 100,00', 'Esta e as próximas2 parcelasR$ 200,00', 'Compra inteira3 parcelasR$ 300,00']);
    expect(component.scope()).toBe('PURCHASE');
    expect(component.date()).toBe(isoDate(0));
  });

  it('estorna a compra inteira sem pedir valor e diz quantas parcelas', () => {
    create();
    const saved = { ...parcel, id: 40, refundOfId: 30 } as Transaction;
    txSpy.refund.and.returnValue(of(saved));
    component.save();
    expect(txSpy.refund).toHaveBeenCalledWith(30, { amount: null, refundDate: isoDate(0), scope: 'PURCHASE' });
    expect(dialogRef.close).toHaveBeenCalledWith({ refund: saved, parcels: 3 });
  });

  it('só esta parcela aceita valor parcial, até o que falta da parcela', () => {
    create();
    component.chooseScope('INSTALLMENT');
    component.amountText.set('100,01');
    component.save();
    fixture.detectChanges();
    expect(txSpy.refund).not.toHaveBeenCalled();
    expect(text()).toContain('O estorno passa do valor da parcela. Ainda dá para estornar R$ 100,00.');

    txSpy.refund.and.returnValue(of({ ...parcel, id: 41 } as Transaction));
    component.amountText.set('40,00');
    component.save();
    expect(txSpy.refund).toHaveBeenCalledWith(30, { amount: 40, refundDate: isoDate(0), scope: 'INSTALLMENT' });
  });

  it('esconde "esta e as próximas" quando ela é igual à compra inteira', () => {
    create({ installment: 100, remaining: 300, remainingCount: 3, purchase: 300, purchaseCount: 3 });
    expect(component.choices().map(c => c.scope)).toEqual(['INSTALLMENT', 'PURCHASE']);
  });
});
