import { TestBed, ComponentFixture } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { HttpErrorResponse } from '@angular/common/http';
import { of, throwError } from 'rxjs';
import { ConfirmPlannedDialogComponent } from './confirm-planned-dialog.component';
import { TransactionService } from '../../core/services/transaction.service';
import { Transaction } from '../../core/models/transaction.models';
import { isoDate } from '../../core/utils/date-format.util';

describe('ConfirmPlannedDialogComponent (#187)', () => {
  let fixture: ComponentFixture<ConfirmPlannedDialogComponent>;
  let component: ConfirmPlannedDialogComponent;
  let txSpy: jasmine.SpyObj<TransactionService>;
  let dialogRef: jasmine.SpyObj<MatDialogRef<ConfirmPlannedDialogComponent>>;

  function setup(referenceDate: string): void {
    const planned = {
      id: 60, type: 'EXPENSE', description: 'Corte de cabelo', amount: 60, referenceDate, planningMonth: '2026-12',
      categoryId: 1, financialAccountId: 9, status: 'PENDING', planned: true
    } as Transaction;
    txSpy = jasmine.createSpyObj<TransactionService>('TransactionService', ['confirmPlanned']);
    dialogRef = jasmine.createSpyObj('MatDialogRef', ['close']);
    TestBed.configureTestingModule({
      imports: [ConfirmPlannedDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MAT_DIALOG_DATA, useValue: { planned } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: TransactionService, useValue: txSpy }
      ]
    });
    fixture = TestBed.createComponent(ConfirmPlannedDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('começa com o valor planejado e o dia planejado, se já passou', () => {
    setup(isoDate(-2));
    expect(text()).toContain('Corte de cabelo · planejado R$');
    expect(component.amountText()).toBe('60,00');
    expect(component.date()).toBe(isoDate(-2));
  });

  it('planejado para depois de hoje começa com a data de hoje', () => {
    setup(isoDate(5));
    expect(component.date()).toBe(isoDate(0));
  });

  it('confirma com o valor e a data reais e fecha com a compra', () => {
    setup(isoDate(0));
    const confirmed = { id: 60, planned: false, amount: 72.5 } as Transaction;
    txSpy.confirmPlanned.and.returnValue(of(confirmed));
    component.amountText.set('72,50');
    component.save();
    expect(txSpy.confirmPlanned).toHaveBeenCalledWith(60, { referenceDate: isoDate(0), amount: 72.5 });
    expect(dialogRef.close).toHaveBeenCalledWith(confirmed);
  });

  it('não aceita data no futuro nem valor vazio', () => {
    setup(isoDate(0));
    component.date.set(isoDate(1));
    component.amountText.set('');
    component.save();
    fixture.detectChanges();
    expect(text()).toContain('A data da compra não pode ser no futuro.');
    expect(text()).toContain('Informe o valor da compra.');
    expect(txSpy.confirmPlanned).not.toHaveBeenCalled();
  });

  it('mostra o erro da API e continua aberto', () => {
    setup(isoDate(0));
    txSpy.confirmPlanned.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 400, error: { status: 400, message: 'Este lançamento não é um gasto planejado.' }
    })));
    component.save();
    fixture.detectChanges();
    expect(text()).toContain('Este lançamento não é um gasto planejado.');
    expect(dialogRef.close).not.toHaveBeenCalled();
  });
});
