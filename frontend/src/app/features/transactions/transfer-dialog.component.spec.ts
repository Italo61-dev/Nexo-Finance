import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of } from 'rxjs';
import { TransferDialogComponent, TransferDialogData } from './transfer-dialog.component';
import { TransferService } from '../../core/services/transfer.service';
import { FinancialAccount } from '../../core/models/account.models';
import { AccountTransfer } from '../../core/models/transfer.models';

describe('TransferDialogComponent', () => {
  let fixture: ComponentFixture<TransferDialogComponent>;
  let component: TransferDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<TransferDialogComponent>>;
  let serviceSpy: jasmine.SpyObj<TransferService>;
  const now = '2026-12-17T10:00:00';
  const acc = (id: number, name: string, type: FinancialAccount['type'], active = true): FinancialAccount =>
    ({ id, userId: 1, name, institution: null, type, active, createdAt: now, updatedAt: now, balance: type === 'CREDIT_CARD' ? null : 100 });
  const checking = acc(1, 'Corrente', 'CHECKING');
  const savings = acc(2, 'Poupança', 'SAVINGS');
  const card = acc(3, 'Roxinho', 'CREDIT_CARD');
  const old = acc(4, 'Antiga', 'WALLET', false);

  function setup(data: Partial<TransferDialogData> = {}): void {
    jasmine.clock().install();
    jasmine.clock().mockDate(new Date(2026, 11, 17, 9, 0));
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close']);
    serviceSpy = jasmine.createSpyObj<TransferService>('TransferService', ['create', 'update']);
    serviceSpy.create.and.returnValue(of({ id: 9 } as AccountTransfer));
    serviceSpy.update.and.returnValue(of({ id: 9 } as AccountTransfer));
    TestBed.configureTestingModule({
      imports: [TransferDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: { accounts: [checking, savings, card, old], ...data } },
        { provide: TransferService, useValue: serviceSpy }
      ]
    });
    fixture = TestBed.createComponent(TransferDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  afterEach(() => jasmine.clock().uninstall());

  it('oferece só contas ativas com saldo e já sugere origem e destino diferentes', () => {
    setup();
    expect(component.usable().map(a => a.name)).toEqual(['Corrente', 'Poupança']);
    expect(component.fromId()).toBe(1);
    expect(component.toId()).toBe(2);
    expect(component.toOptions().map(o => o.value)).toEqual([2]);
  });

  it('transfere com valor, data e descrição', () => {
    setup();
    component.amountText.set('300,50');
    component.description.set('guardar');
    component.save();
    expect(serviceSpy.create).toHaveBeenCalledWith({
      fromAccountId: 1, toAccountId: 2, amount: 300.5, transferDate: '2026-12-17', description: 'Guardar'
    });
    expect(dialogRefSpy.close).toHaveBeenCalledWith({ id: 9 } as AccountTransfer);
  });

  it('trocar inverte origem e destino; escolher a mesma conta na origem muda o destino', () => {
    setup();
    component.swap();
    expect([component.fromId(), component.toId()]).toEqual([2, 1]);
    component.pickFrom(1);
    expect(component.toId()).toBe(2);
  });

  it('não salva sem valor nem com data futura', () => {
    setup();
    component.save();
    expect(component.amountError()).toBeTruthy();
    component.amountText.set('10');
    component.date.set('2026-12-18');
    component.save();
    expect(component.dateError()).toContain('futuro');
    expect(serviceSpy.create).not.toHaveBeenCalled();
  });

  it('com menos de duas contas, explica o que falta', () => {
    setup({ accounts: [checking, card] });
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('pelo menos duas contas');
  });

  it('editar vem preenchido, aceita a conta arquivada já usada e salva na mesma transferência', () => {
    const transfer: AccountTransfer = { id: 5, fromAccountId: 4, fromAccountName: 'Antiga', toAccountId: 1, toAccountName: 'Corrente', amount: 50, transferDate: '2026-12-10', description: null };
    setup({ transfer });
    expect(component.usable().map(a => a.name)).toContain('Antiga');
    expect(component.amountText()).toBe('50,00');
    component.save();
    expect(serviceSpy.update).toHaveBeenCalledWith(5, jasmine.objectContaining({ fromAccountId: 4, toAccountId: 1, amount: 50, transferDate: '2026-12-10' }));
  });
});
