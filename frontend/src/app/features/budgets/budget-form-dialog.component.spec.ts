import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';
import { BudgetFormDialogComponent, BudgetFormDialogData } from './budget-form-dialog.component';
import { BudgetService } from '../../core/services/budget.service';
import { BudgetDetail } from '../../core/models/budget.models';
import { Category } from '../../core/models/category.models';

describe('BudgetFormDialogComponent', () => {
  let fixture: ComponentFixture<BudgetFormDialogComponent>;
  let component: BudgetFormDialogComponent;
  let budgetSpy: jasmine.SpyObj<BudgetService>;
  let dialogRef: jasmine.SpyObj<MatDialogRef<BudgetFormDialogComponent>>;

  const market = { id: 3, name: 'Mercado', type: 'EXPENSE', active: true } as Category;
  const detail: BudgetDetail = {
    budget: {
      id: 10, userId: 1, categoryId: 3, categoryName: 'Mercado', referenceMonth: '2026-12', limitAmount: 1000,
      alertPercentage: 80, inheritedAlertPercentage: true, createdAt: '', updatedAt: ''
    },
    spentAmount: 850, remainingAmount: 150, reachedPercentage: 85, alertStatus: 'WARNING', alert: null
  };

  function setup(data: Partial<BudgetFormDialogData>): void {
    budgetSpy = jasmine.createSpyObj<BudgetService>('BudgetService', ['create', 'update']);
    budgetSpy.create.and.returnValue(of(detail));
    budgetSpy.update.and.returnValue(of(detail));
    dialogRef = jasmine.createSpyObj('MatDialogRef', ['close']);
    TestBed.configureTestingModule({
      imports: [BudgetFormDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MAT_DIALOG_DATA, useValue: { month: '2026-12', categories: [market], spent: { 3: 850 }, defaultAlertPercentage: 80, ...data } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: BudgetService, useValue: budgetSpy }
      ]
    });
    fixture = TestBed.createComponent(BudgetFormDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  it('cria o teto seguindo o padrão do perfil e mostra quanto já foi gasto', () => {
    setup({ categoryId: 3 });
    component.amountText.set('1.000,00');
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent!.replace(/\s/g, ' ');
    expect(text).toContain('R$ 850,00');
    expect(text).toContain('85% do teto');
    expect(text).toContain('e os meses seguintes. Os meses anteriores não mudam.');
    expect(component.previewStatus()).toBe('WARNING');

    component.save();
    expect(budgetSpy.create).toHaveBeenCalledWith({ categoryId: 3, referenceMonth: '2026-12', limitAmount: 1000, alertPercentage: null });
    expect(dialogRef.close).toHaveBeenCalledWith(detail);
  });

  it('exige categoria e valor', () => {
    setup({});
    component.save();
    fixture.detectChanges();
    expect(budgetSpy.create).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Escolha uma categoria.');
  });

  it('edita com percentual próprio', () => {
    setup({ detail });
    expect(component.amountText()).toBe('1.000,00');
    component.setAlert(90);
    component.save();
    expect(budgetSpy.update).toHaveBeenCalledWith(10, { limitAmount: 1000, alertPercentage: 90 });
  });
});
