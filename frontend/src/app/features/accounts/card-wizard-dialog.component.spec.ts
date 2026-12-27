import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { Subject, of, throwError } from 'rxjs';
import { CARD_WIZARD_BACK, CardWizardDialogComponent, CardWizardDialogData } from './card-wizard-dialog.component';
import { CreditCardService } from '../../core/services/credit-card.service';
import { BillingCycle, CreditCard } from '../../core/models/credit-card.models';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

describe('CardWizardDialogComponent', () => {
  let fixture: ComponentFixture<CardWizardDialogComponent>;
  let component: CardWizardDialogComponent;
  let dialogRefSpy: jasmine.SpyObj<MatDialogRef<CardWizardDialogComponent>>;
  let serviceSpy: jasmine.SpyObj<CreditCardService>;

  const cycles: BillingCycle[] = [
    { purchasesFrom: '2026-12-03', purchasesUntil: '2027-01-02', closingDate: '2027-01-03', dueDate: '2027-01-11', planningMonth: '2027-01' },
    { purchasesFrom: '2027-01-03', purchasesUntil: '2027-02-02', closingDate: '2027-02-03', dueDate: '2027-02-10', planningMonth: '2027-02' }
  ];
  const saved = { accountId: 9, name: 'Roxinho' } as CreditCard;

  function setup(data: CardWizardDialogData = {}): void {
    dialogRefSpy = jasmine.createSpyObj('MatDialogRef', ['close', 'backdropClick', 'keydownEvents']);
    dialogRefSpy.backdropClick.and.returnValue(new Subject<MouseEvent>());
    dialogRefSpy.keydownEvents.and.returnValue(new Subject<KeyboardEvent>());
    serviceSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['previewCycles', 'previewSettings', 'createCard', 'updateCard']);
    serviceSpy.previewCycles.and.returnValue(of(cycles));
    serviceSpy.previewSettings.and.returnValue(of({ currentKept: false, cycles }));
    serviceSpy.createCard.and.returnValue(of(saved));
    serviceSpy.updateCard.and.returnValue(of(saved));

    TestBed.configureTestingModule({
      imports: [CardWizardDialogComponent],
      providers: [
        provideNoopAnimations(),
        { provide: MatDialogRef, useValue: dialogRefSpy },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: CreditCardService, useValue: serviceSpy }
      ]
    });
    fixture = TestBed.createComponent(CardWizardDialogComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  function fillUntilCycle(): void {
    component.pickBank('NUBANK');
    component.next();
    component.nickname.set('Roxinho');
    component.lastFour.set('1234');
    component.limitText.set('5.000');
    component.next();
  }

  it('etapa 1: mostra os 12 bancos e outro banco, e só avança com banco escolhido', () => {
    setup();
    const banks = (fixture.nativeElement as HTMLElement).querySelectorAll('.bank');
    expect(banks.length).toBe(13);
    expect(component.canContinue()).toBeFalse();

    component.pickBank('ITAU');
    expect(component.canContinue()).toBeTrue();
    expect(component.theme().name).toBe('Itaú');
  });

  it('busca bancos sem diferenciar acentos', () => {
    setup();
    component.query.set('itau');
    expect(component.banks().map(b => b.name)).toEqual(['Itaú']);
  });

  it('outro banco exige o nome e usa a cor escolhida no cartão', () => {
    setup();
    component.pickBank('OTHER');
    expect(component.canContinue()).toBeFalse();
    component.otherBankName.set('Sicredi');
    component.color.set('WINE');
    expect(component.canContinue()).toBeTrue();
    expect(component.theme().name).toBe('Sicredi');
    expect(component.theme().background).toContain('#7D1F3A');
  });

  it('etapa 2: exige apelido, 4 números e limite maior que zero', () => {
    setup();
    component.pickBank('NUBANK');
    component.next();
    component.nickname.set('Roxinho');
    component.lastFour.set('123');
    component.limitText.set('5.000');
    expect(component.canContinue()).toBeFalse();
    component.lastFour.set('1234');
    expect(component.canContinue()).toBeTrue();
    expect(component.limitLabel().replace(/\s/g, ' ')).toBe('R$ 5.000');
    component.limitText.set('0');
    expect(component.canContinue()).toBeFalse();
  });

  it('etapa 3: busca as faturas na API e mostra o mês de planejamento', fakeAsync(() => {
    setup();
    fillUntilCycle();
    expect(component.step()).toBe(3);
    expect(component.canContinue()).toBeFalse();

    component.pickDueDay(10);
    tick(200);
    fixture.detectChanges();

    expect(serviceSpy.previewCycles).toHaveBeenCalledWith(10, 7, 3);
    expect(text()).toContain('Fatura de janeiro (aberta)');
    expect(text()).toContain('Planejamento Janeiro');
    expect(text()).toContain('seg, 11/01');
    expect(component.canContinue()).toBeTrue();

    component.changeClosingDays(1);
    tick(200);
    expect(serviceSpy.previewCycles).toHaveBeenCalledWith(10, 8, 3);
  }));

  it('limita a antecedência do fechamento entre 1 e 25 dias', () => {
    setup();
    component.closingDays.set(25);
    component.changeClosingDays(1);
    expect(component.closingDays()).toBe(25);
    component.closingDays.set(1);
    component.changeClosingDays(-1);
    expect(component.closingDays()).toBe(1);
  });

  it('cadastra cartão novo com os dados das etapas', fakeAsync(() => {
    setup({ initialName: 'Viagem' });
    expect(component.nickname()).toBe('Viagem');
    fillUntilCycle();
    component.pickDueDay(10);
    tick(200);
    component.next();
    expect(component.step()).toBe(4);
    fixture.detectChanges();
    expect(text()).toContain('Todo dia 10');

    component.next();
    expect(serviceSpy.createCard).toHaveBeenCalledWith({
      name: 'Roxinho', bank: 'NUBANK', otherBankName: null, color: null,
      lastFourDigits: '1234', creditLimit: 5000, dueDay: 10, closingDaysBeforeDue: 7
    });
    expect(dialogRefSpy.close).toHaveBeenCalledWith(saved);
  }));

  it('ao editar, vem preenchido e salva na conta existente', fakeAsync(() => {
    const card = {
      accountId: 5, name: 'Roxinho', bank: 'OTHER', bankName: 'Sicredi', color: 'GOLD', lastFourDigits: '4321',
      creditLimit: 2500.5, dueDay: 15, closingDaysBeforeDue: 10
    } as CreditCard;
    setup({ accountId: 5, card });
    expect(component.otherBankName()).toBe('Sicredi');
    expect(component.limitText()).toBe('2.500,50');
    tick(200);
    component.step.set(4);
    component.next();
    expect(serviceSpy.updateCard).toHaveBeenCalledWith(5, jasmine.objectContaining({ bank: 'OTHER', otherBankName: 'Sicredi', color: 'GOLD', creditLimit: 2500.5 }));
  }));

  describe('#184: editar o vencimento', () => {
    const card = {
      accountId: 5, name: 'Roxinho', bank: 'NUBANK', bankName: 'Nubank', lastFourDigits: '4321',
      creditLimit: 2500, dueDay: 20, closingDaysBeforeDue: 7
    } as CreditCard;
    const kept: BillingCycle[] = [
      { purchasesFrom: '2026-12-13', purchasesUntil: '2027-01-12', closingDate: '2027-01-13', dueDate: '2027-01-20', planningMonth: '2027-01' },
      { purchasesFrom: '2027-01-13', purchasesUntil: '2027-02-02', closingDate: '2027-02-03', dueDate: '2027-02-10', planningMonth: '2027-02' }
    ];

    function openSummary(): void {
      component.pickDueDay(10);
      tick(200);
      component.step.set(4);
      fixture.detectChanges();
    }

    it('usa a prévia do próprio cartão, que conhece a fatura aberta', fakeAsync(() => {
      setup({ accountId: 5, card });
      tick(200);
      expect(serviceSpy.previewSettings).toHaveBeenCalledWith(5, 20, 7, 3);
      expect(serviceSpy.previewCycles).not.toHaveBeenCalled();
    }));

    it('com compras na fatura aberta, o resumo avisa que ela continua vencendo no dia antigo', fakeAsync(() => {
      setup({ accountId: 5, card });
      serviceSpy.previewSettings.and.returnValue(of({ currentKept: true, cycles: kept }));
      openSummary();
      expect(serviceSpy.previewSettings).toHaveBeenCalledWith(5, 10, 7, 3);
      expect(text()).toContain('Sua fatura atual continua vencendo em 20/01. O dia 10 vale a partir de fevereiro.');
      expect(text()).toContain('Vence 20/01');
    }));

    it('só o fechamento mudou: avisa a data de fechamento que fica', fakeAsync(() => {
      setup({ accountId: 5, card });
      serviceSpy.previewSettings.and.returnValue(of({ currentKept: true, cycles: kept }));
      component.changeClosingDays(1);
      tick(200);
      component.step.set(4);
      fixture.detectChanges();
      expect(text()).toContain('Sua fatura atual continua fechando em 13/01. O novo fechamento vale a partir da fatura de fevereiro.');
    }));

    it('sem mudar vencimento nem fechamento, não avisa', fakeAsync(() => {
      setup({ accountId: 5, card });
      serviceSpy.previewSettings.and.returnValue(of({ currentKept: true, cycles: kept }));
      component.pickDueDay(20);
      tick(200);
      component.step.set(4);
      fixture.detectChanges();
      expect(text()).not.toContain('Sua fatura atual continua');
    }));

    it('sem compras na fatura aberta, mostra o novo vencimento sem aviso', fakeAsync(() => {
      setup({ accountId: 5, card });
      openSummary();
      expect(text()).not.toContain('Sua fatura atual continua');
      expect(text()).toContain('Vence 11/01');
    }));
  });

  it('mostra o erro da API e mantém o passo a passo aberto', fakeAsync(() => {
    setup();
    serviceSpy.createCard.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 409, error: { status: 409, message: "Já existe uma conta chamada 'Roxinho' (inclusive entre as arquivadas)" }
    })));
    fillUntilCycle();
    component.pickDueDay(10);
    tick(200);
    component.next();
    component.next();
    fixture.detectChanges();
    expect(text()).toContain('Já existe uma conta');
    expect(dialogRefSpy.close).not.toHaveBeenCalled();
  }));

  it('fecha avisando sessão expirada', fakeAsync(() => {
    setup();
    serviceSpy.createCard.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    fillUntilCycle();
    component.pickDueDay(10);
    tick(200);
    component.next();
    component.next();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(DIALOG_UNAUTHORIZED);
  }));

  it('voltar na primeira etapa fecha; nas outras volta uma etapa', () => {
    setup();
    component.pickBank('NUBANK');
    component.next();
    component.back();
    expect(component.step()).toBe(1);
    component.back();
    expect(dialogRefSpy.close).toHaveBeenCalled();
  });

  it('vindo da escolha do tipo, voltar na primeira etapa retorna para lá', () => {
    setup({ fromTypePicker: true });
    expect((fixture.nativeElement as HTMLElement).querySelector('.square-btn mat-icon')?.textContent).toBe('arrow_back');
    component.back();
    expect(dialogRefSpy.close).toHaveBeenCalledWith(CARD_WIZARD_BACK);
  });
});
