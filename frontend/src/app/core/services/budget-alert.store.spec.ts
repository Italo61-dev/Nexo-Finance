import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { BudgetAlertStore, alertMessage } from './budget-alert.store';
import { BudgetService } from './budget.service';
import { BudgetAlert } from '../models/budget.models';

describe('BudgetAlertStore', () => {
  let store: BudgetAlertStore;
  let budgetSpy: jasmine.SpyObj<BudgetService>;

  const alert = (status: BudgetAlert['alertStatus'], percent: number, read = false): BudgetAlert => ({
    id: 7, userId: 1, categoryId: 3, categoryName: 'Alimentação', referenceMonth: '2026-12', alertStatus: status,
    spentAmount: percent * 10, reachedPercentage: percent, notifiedAt: null, read, createdAt: '', updatedAt: ''
  });

  beforeEach(() => {
    budgetSpy = jasmine.createSpyObj<BudgetService>('BudgetService', ['getAlerts', 'markAlertRead']);
    budgetSpy.getAlerts.and.returnValue(of([]));
    TestBed.configureTestingModule({ providers: [{ provide: BudgetService, useValue: budgetSpy }] });
    store = TestBed.inject(BudgetAlertStore);
  });

  it('avisa só quando a faixa piora', () => {
    store.remember([alert('NORMAL', 50)]);
    let changed: BudgetAlert[] = [];

    budgetSpy.getAlerts.and.returnValue(of([alert('WARNING', 85)]));
    store.checkChanges([{ categoryId: 3, month: '2026-12' }]).subscribe(list => (changed = list));
    expect(budgetSpy.getAlerts).toHaveBeenCalledWith({ month: '2026-12', includeNormal: true });
    expect(changed.map(a => a.alertStatus)).toEqual(['WARNING']);

    // Mesma faixa: sem aviso
    budgetSpy.getAlerts.and.returnValue(of([alert('WARNING', 90)]));
    store.checkChanges([{ categoryId: 3, month: '2026-12' }]).subscribe(list => (changed = list));
    expect(changed).toEqual([]);
  });

  it('sem faixa anotada, avisa se o alerta está disparado e não lido', () => {
    let changed: BudgetAlert[] = [];
    budgetSpy.getAlerts.and.returnValue(of([alert('EXCEEDED', 120, true)]));
    store.checkChanges([{ categoryId: 3, month: '2027-01' }]).subscribe(list => (changed = list));
    expect(changed).toEqual([]);

    budgetSpy.getAlerts.and.returnValue(of([{ ...alert('EXCEEDED', 120), referenceMonth: '2027-02' }]));
    store.checkChanges([{ categoryId: 3, month: '2027-02' }]).subscribe(list => (changed = list));
    expect(changed.length).toBe(1);
  });

  it('conta os não lidos e marca todos como lidos', () => {
    budgetSpy.getAlerts.and.returnValue(of([alert('WARNING', 85), { ...alert('NORMAL', 10), id: 8 }]));
    budgetSpy.markAlertRead.and.returnValue(of(alert('WARNING', 85, true)));
    store.refresh();
    expect(store.unreadCount()).toBe(1);
    store.markAllRead();
    expect(budgetSpy.markAlertRead).toHaveBeenCalledOnceWith(7);
    expect(store.unreadCount()).toBe(0);
  });

  it('escreve a mensagem do aviso', () => {
    expect(alertMessage(alert('WARNING', 85.4))).toBe('Alimentação chegou a 85% do teto');
    expect(alertMessage(alert('LIMIT_REACHED', 100))).toBe('Alimentação chegou ao teto');
    expect(alertMessage(alert('EXCEEDED', 130))).toBe('Alimentação passou do teto (130%)');
  });
});
