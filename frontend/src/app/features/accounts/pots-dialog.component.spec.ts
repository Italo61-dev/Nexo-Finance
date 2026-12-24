import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';
import { PotsDialogComponent } from './pots-dialog.component';
import { PotService } from '../../core/services/pot.service';
import { FinancialAccount, Pot } from '../../core/models/account.models';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

describe('PotsDialogComponent (#177)', () => {
  let fixture: ComponentFixture<PotsDialogComponent>;
  let component: PotsDialogComponent;
  let ref: jasmine.SpyObj<MatDialogRef<PotsDialogComponent>>;
  let service: jasmine.SpyObj<PotService>;
  let onChange: jasmine.Spy;
  const now = '2026-12-24T10:00:00';
  const trip: Pot = { id: 1, name: 'Viagem', balance: 300 };
  const tax: Pot = { id: 2, name: 'IPVA', balance: 200 };
  const account = (pots: Pot[]): FinancialAccount =>
    ({ id: 7, userId: 1, name: 'Mercado Pago', institution: null, type: 'CHECKING', active: true, createdAt: now, updatedAt: now, balance: 1000, pots });

  function setup(pots: Pot[], potId?: number): void {
    ref = jasmine.createSpyObj('MatDialogRef', ['close']);
    service = jasmine.createSpyObj<PotService>('PotService', ['create', 'rename', 'delete', 'move', 'getMovements']);
    service.getMovements.and.returnValue(of([{ id: 5, type: 'DEPOSIT', amount: 300, date: '2026-12-20' }]));
    onChange = jasmine.createSpy('onChange');
    TestBed.configureTestingModule({
      imports: [PotsDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: { account: account(pots), potId, onChange } },
        { provide: PotService, useValue: service }
      ]
    });
    fixture = TestBed.createComponent(PotsDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  const text = () => (fixture.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');

  it('mostra o disponível, o guardado e cada cofrinho', () => {
    setup([tax, trip]);
    expect(component.available()).toBe(500);
    expect(component.saved()).toBe(500);
    expect(text()).toContain('IPVA');
    expect(text()).toContain('Viagem');
  });

  it('cria um cofrinho com valor já guardado e avisa a Carteira', () => {
    setup([]);
    component.go('create');
    component.create();
    expect(component.nameError()).toContain('Dê um nome');
    component.name.set(' Viagem ');
    component.amountText.set('300,00');
    component.alreadyInBalance.set(false);
    fixture.detectChanges();
    expect(text()).toContain('Esse valor já está no saldo');
    const updated = account([trip]);
    service.create.and.returnValue(of(updated));
    component.create();
    expect(service.create).toHaveBeenCalledWith(7, { name: 'Viagem', initialAmount: 300, alreadyInBalance: false });
    expect(onChange).toHaveBeenCalledWith(updated);
    expect(component.view()).toBe('list');
  });

  it('guarda e resgata, sem passar do que há em cada lado', () => {
    setup([tax, trip], 1);
    expect(component.view()).toBe('pot');
    expect(text()).toContain('Guardou 20/12');

    component.startMove('WITHDRAW');
    component.amountText.set('300,01');
    component.move();
    expect(component.moveError()).toBe('O cofrinho não tem esse valor.');
    component.startMove('DEPOSIT');
    component.amountText.set('500,01');
    component.move();
    expect(component.moveError()).toContain('não tem esse valor disponível');
    expect(service.move).not.toHaveBeenCalled();

    service.move.and.returnValue(of(account([tax, { ...trip, balance: 400 }])));
    component.amountText.set('100,00');
    component.move();
    expect(service.move).toHaveBeenCalledWith(7, 1, { type: 'DEPOSIT', amount: 100, date: component.date() });
    expect(component.view()).toBe('pot');
    expect(component.current()!.balance).toBe(400);
    expect(component.available()).toBe(400);
  });

  it('renomeia e exclui avisando que o dinheiro volta para a conta', () => {
    setup([trip], 1);
    component.startRename();
    expect(component.name()).toBe('Viagem');
    component.name.set('Férias');
    service.rename.and.returnValue(of(account([{ ...trip, name: 'Férias' }])));
    component.rename();
    expect(service.rename).toHaveBeenCalledWith(7, 1, 'Férias');

    component.go('delete');
    fixture.detectChanges();
    expect(text()).toContain('voltam para o disponível');
    service.delete.and.returnValue(of(account([])));
    component.remove();
    expect(component.view()).toBe('list');
    expect(component.available()).toBe(1000);
  });

  it('mostra o erro da API e fecha quando a sessão expira', () => {
    setup([trip], 1);
    component.go('delete');
    service.delete.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    component.remove();
    expect(component.error()).toBeTruthy();
    expect(component.saving()).toBeFalse();
    service.delete.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.remove();
    expect(ref.close).toHaveBeenCalledWith(DIALOG_UNAUTHORIZED);
  });
});
