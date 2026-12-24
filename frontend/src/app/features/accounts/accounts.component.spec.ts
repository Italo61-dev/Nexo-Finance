import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter, Router } from '@angular/router';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Subject, of, throwError } from 'rxjs';
import { AccountsComponent } from './accounts.component';
import { AccountService } from '../../core/services/account.service';
import { CreditCardService } from '../../core/services/credit-card.service';
import { CreditCard } from '../../core/models/credit-card.models';
import { AccountFormDialogComponent } from './account-form-dialog.component';
import { CARD_WIZARD_BACK, CardWizardDialogComponent, CardWizardDialogData } from './card-wizard-dialog.component';
import { AuthService } from '../../core/services/auth.service';
import { FinancialAccount } from '../../core/models/account.models';
import { AccountFormDialogData } from './account-form-dialog.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

describe('AccountsComponent', () => {
  let fixture: ComponentFixture<AccountsComponent>;
  let component: AccountsComponent;
  let accountServiceSpy: jasmine.SpyObj<AccountService>;
  let creditCardServiceSpy: jasmine.SpyObj<CreditCardService>;
  let authServiceSpy: jasmine.SpyObj<AuthService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;
  let snackAction: Subject<void>;
  let router: Router;

  const now = '2026-12-01T10:00:00';
  const nubank: FinancialAccount = { id: 1, userId: 5, name: 'Nubank', institution: 'Nu Pagamentos', type: 'CHECKING', active: true, createdAt: now, updatedAt: now };
  const poupanca: FinancialAccount = { id: 2, userId: 5, name: 'Poupança', institution: 'Caixa', type: 'SAVINGS', active: true, createdAt: now, updatedAt: now };
  const carteira: FinancialAccount = { id: 3, userId: 5, name: 'Carteira', institution: null, type: 'WALLET', active: true, createdAt: now, updatedAt: now };
  const roxinho: FinancialAccount = { id: 5, userId: 5, name: 'Roxinho', institution: 'Nubank', type: 'CREDIT_CARD', active: true, createdAt: now, updatedAt: now };
  const semDados: FinancialAccount = { id: 6, userId: 5, name: 'Cartão do onboarding', institution: null, type: 'CREDIT_CARD', active: true, createdAt: now, updatedAt: now };
  const roxinhoCard: CreditCard = {
    accountId: 5, name: 'Roxinho', bank: 'NUBANK', bankName: 'Nubank', color: null, lastFourDigits: '1234', creditLimit: 5000,
    dueDay: 10, closingDaysBeforeDue: 7, active: true, createdAt: now, updatedAt: now,
    openCycle: { purchasesFrom: '2026-12-03', purchasesUntil: '2027-01-02', closingDate: '2027-01-03', dueDate: '2027-01-11', planningMonth: '2027-01' }
  };
  const antiga: FinancialAccount = { id: 4, userId: 5, name: 'Conta antiga', institution: 'Itaú', type: 'CHECKING', active: false, createdAt: now, updatedAt: now };

  function dialogReturning(result: unknown): void {
    dialogSpy.open.and.returnValue({ afterClosed: () => of(result) } as never);
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  beforeEach(async () => {
    accountServiceSpy = jasmine.createSpyObj<AccountService>('AccountService', [
      'getAccounts', 'createAccount', 'updateAccount', 'archiveAccount', 'restoreAccount', 'deleteAccountPermanently'
    ]);
    authServiceSpy = jasmine.createSpyObj<AuthService>('AuthService', ['logout']);
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    snackBarSpy = jasmine.createSpyObj<MatSnackBar>('MatSnackBar', ['open']);
    snackAction = new Subject<void>();
    snackBarSpy.open.and.returnValue({ onAction: () => snackAction.asObservable() } as never);
    accountServiceSpy.getAccounts.and.returnValue(of([poupanca, nubank, antiga, carteira]));
    creditCardServiceSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getCards']);
    creditCardServiceSpy.getCards.and.returnValue(of([]));

    await TestBed.configureTestingModule({
      imports: [AccountsComponent],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: AccountService, useValue: accountServiceSpy },
        { provide: CreditCardService, useValue: creditCardServiceSpy },
        { provide: AuthService, useValue: authServiceSpy }
      ]
    })
      .overrideProvider(MatDialog, { useValue: dialogSpy })
      .overrideProvider(MatSnackBar, { useValue: snackBarSpy })
      .compileComponents();

    router = TestBed.inject(Router);
    spyOn(router, 'navigate').and.resolveTo(true);
    fixture = TestBed.createComponent(AccountsComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('carrega todas as contas da API e separa ativas e arquivadas', () => {
    expect(accountServiceSpy.getAccounts).toHaveBeenCalledWith({ includeArchived: true });
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Carteira', 'Nubank', 'Poupança']);
    expect(component.archivedAccounts().map(a => a.name)).toEqual(['Conta antiga']);
    expect(text()).toContain('Nu Pagamentos · Conta corrente');
    expect(text()).toContain('3 ativas · 1 arquivada');
  });

  it('busca por nome, instituição ou tipo sem diferenciar acentos', () => {
    component.search.set('poupanca');
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Poupança']);
    component.search.set('caixa');
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Poupança']);
    component.search.set('corrente');
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Nubank']);
  });

  it('mostra chips só dos tipos existentes e filtra por tipo', () => {
    expect(component.typeChips().map(c => c.label)).toEqual(['Todas', 'Conta corrente', 'Poupança', 'Dinheiro em espécie']);
    component.typeFilter.set('WALLET');
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Carteira']);
  });

  it('não mostra chips quando só existe um tipo', () => {
    component.setView('ARCHIVED');
    expect(component.typeChips()).toEqual([]);
  });

  it('mostra a aba de arquivadas', () => {
    component.setView('ARCHIVED');
    fixture.detectChanges();
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Conta antiga']);
    expect(text()).toContain('Deslize para restaurar');
  });

  it('mostra convite para a primeira conta quando não há nenhuma', () => {
    accountServiceSpy.getAccounts.and.returnValue(of([]));
    component.loadAll();
    fixture.detectChanges();
    expect(text()).toContain('Sua carteira está vazia');
  });

  it('mostra erro de carregamento com opção de tentar novamente', () => {
    accountServiceSpy.getAccounts.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    component.loadAll();
    fixture.detectChanges();
    expect(component.loadError()).toBe('Não foi possível carregar as contas.');
    expect(text()).toContain('Tentar novamente');
  });

  it('redireciona para o login quando a sessão expira', () => {
    accountServiceSpy.getAccounts.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.loadAll();
    expect(authServiceSpy.logout).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('cria conta pelo formulário usando o tipo do filtro atual', () => {
    const created: FinancialAccount = { ...carteira, id: 9, name: 'Cofrinho' };
    dialogReturning(created);
    component.typeFilter.set('WALLET');
    component.openCreate();

    const data = dialogSpy.open.calls.mostRecent().args[1]!.data as AccountFormDialogData;
    expect(data.initial?.type).toBe('WALLET');
    accountServiceSpy.createAccount.and.returnValue(of(created));
    data.save({ name: 'Cofrinho', institution: null, type: 'WALLET' }).subscribe();
    expect(accountServiceSpy.createAccount).toHaveBeenCalledWith({ name: 'Cofrinho', institution: null, type: 'WALLET' });
    expect(component.activeAccounts().some(a => a.id === 9)).toBeTrue();
  });

  it('edita conta mantendo a lista em ordem alfabética', () => {
    dialogReturning({ ...nubank, name: 'Banco Roxo' });
    component.onAction(nubank, 'edit');

    const data = dialogSpy.open.calls.mostRecent().args[1]!.data as AccountFormDialogData;
    expect(data.initial).toEqual({ name: 'Nubank', institution: 'Nu Pagamentos', type: 'CHECKING' });
    expect(component.visibleAccounts().map(a => a.name)).toEqual(['Banco Roxo', 'Carteira', 'Poupança']);
  });

  it('arquiva pelo deslizar e permite desfazer', () => {
    accountServiceSpy.archiveAccount.and.returnValue(of(void 0));
    accountServiceSpy.restoreAccount.and.returnValue(of(nubank));

    component.onAction(nubank, 'archive');
    expect(accountServiceSpy.archiveAccount).toHaveBeenCalledWith(1);
    expect(component.activeAccounts().some(a => a.id === 1)).toBeFalse();
    expect(component.archivedAccounts().some(a => a.id === 1)).toBeTrue();
    expect(snackBarSpy.open.calls.mostRecent().args[1]).toBe('Desfazer');

    snackAction.next();
    expect(accountServiceSpy.restoreAccount).toHaveBeenCalledWith(1);
    expect(component.activeAccounts().some(a => a.id === 1)).toBeTrue();
  });

  it('restaura conta arquivada', () => {
    accountServiceSpy.restoreAccount.and.returnValue(of({ ...antiga, active: true }));
    component.onAction(antiga, 'restore');
    expect(component.archivedAccounts()).toEqual([]);
  });

  it('exclui de vez após confirmação', () => {
    dialogReturning(true);
    accountServiceSpy.deleteAccountPermanently.and.returnValue(of(void 0));
    component.onAction(carteira, 'delete');

    const confirm = dialogSpy.open.calls.mostRecent().args[1]!.data as { message: string };
    expect(confirm.message).toContain('nunca foi usado');
    expect(accountServiceSpy.deleteAccountPermanently).toHaveBeenCalledWith(3);
    expect(component.accounts().some(a => a.id === 3)).toBeFalse();
  });

  it('não exclui quando a confirmação é cancelada', () => {
    dialogReturning(false);
    component.onAction(carteira, 'delete');
    expect(accountServiceSpy.deleteAccountPermanently).not.toHaveBeenCalled();
  });

  it('quando a conta já foi usada (409), explica e oferece arquivar', () => {
    dialogReturning(true);
    accountServiceSpy.deleteAccountPermanently.and.returnValue(throwError(() => new HttpErrorResponse({
      status: 409,
      error: { status: 409, message: 'Esta conta já foi usada em lançamentos e não pode ser excluída. Arquive-a para preservar o histórico.' }
    })));
    accountServiceSpy.archiveAccount.and.returnValue(of(void 0));

    component.onAction(nubank, 'delete');
    const [message, action] = snackBarSpy.open.calls.mostRecent().args;
    expect(message).toContain('já foi usada');
    expect(action).toBe('Arquivar');

    snackAction.next();
    expect(accountServiceSpy.archiveAccount).toHaveBeenCalledWith(1);
  });

  it('redireciona para o login quando o formulário informa sessão expirada', () => {
    dialogReturning(DIALOG_UNAUTHORIZED);
    component.openCreate();
    expect(authServiceSpy.logout).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  describe('cartões de crédito', () => {
    beforeEach(() => {
      accountServiceSpy.getAccounts.and.returnValue(of([nubank, roxinho, semDados]));
      creditCardServiceSpy.getCards.and.returnValue(of([roxinhoCard]));
      component.loadAll();
      fixture.detectChanges();
    });

    it('mostra banco, final e vencimento do cartão, com o logo do banco', () => {
      expect(creditCardServiceSpy.getCards).toHaveBeenCalledWith({ includeArchived: true });
      expect(text()).toContain('Nubank · final 1234');
      const logo = (fixture.nativeElement as HTMLElement).querySelector('.avatar.logo img') as HTMLImageElement;
      expect(logo.getAttribute('src')).toBe('banks/nubank.png');
    });

    it('avisa quando uma conta de cartão ainda não tem os dados do cartão', () => {
      expect(text()).toContain('Complete os dados do cartão');
    });

    it('editar um cartão abre o passo a passo com os dados atuais', () => {
      dialogReturning(undefined);
      component.onAction(roxinho, 'edit');
      const [componentType, config] = dialogSpy.open.calls.mostRecent().args;
      expect(componentType).toBe(CardWizardDialogComponent);
      expect((config!.data as CardWizardDialogData)).toEqual({ accountId: 5, card: roxinhoCard, initialName: 'Roxinho' });
    });

    it('editar uma conta de cartão sem dados abre o passo a passo para completar', () => {
      dialogReturning(undefined);
      component.onAction(semDados, 'edit');
      const data = dialogSpy.open.calls.mostRecent().args[1]!.data as CardWizardDialogData;
      expect(data.accountId).toBe(6);
      expect(data.card).toBeUndefined();
    });

    it('escolher "Cartão de crédito" no formulário segue para o passo a passo e recarrega ao salvar', () => {
      dialogSpy.open.and.returnValues(
        { afterClosed: () => of({ openCardWizard: true, name: 'Viagem' }) } as never,
        { afterClosed: () => of(roxinhoCard) } as never
      );
      component.openCreate();

      const [wizardType, wizardConfig] = dialogSpy.open.calls.mostRecent().args;
      expect(wizardType).toBe(CardWizardDialogComponent);
      expect(wizardConfig!.data as CardWizardDialogData).toEqual({ initialName: 'Viagem', fromTypePicker: true });
      expect(wizardConfig!.panelClass).toBe('nexo-sheet-full');
      expect(accountServiceSpy.getAccounts).toHaveBeenCalledTimes(3);
      expect(snackBarSpy.open.calls.mostRecent().args[0]).toBe('Cartão "Roxinho" cadastrado.');
    });
  
    it('voltar no passo a passo do cartão reabre a escolha do tipo', () => {
      dialogSpy.open.and.returnValues(
        { afterClosed: () => of({ openCardWizard: true, name: '' }) } as never,
        { afterClosed: () => of(CARD_WIZARD_BACK) } as never,
        { afterClosed: () => of(undefined) } as never
      );
      component.openCreate();
      expect(dialogSpy.open).toHaveBeenCalledTimes(3);
      expect(dialogSpy.open.calls.mostRecent().args[0]).toBe(AccountFormDialogComponent);
    });
  });

  it('carteira vazia: o botão de adicionar fica na caixa vazia e sai do topo', () => {
    accountServiceSpy.getAccounts.and.returnValue(of([]));
    component.loadAll();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(component.showsFirstItemInvite()).toBeTrue();
    expect(el.querySelector('.top .new-btn')).toBeNull();
    expect(el.querySelector('.empty-card .invite-btn')).not.toBeNull();
  });

  it('conta com cofrinhos mostra o disponível, o guardado e cada cofrinho (#177)', () => {
    const base = component.accounts().find(a => a.name === 'Nubank')!;
    component.accounts.set([{ ...base, balance: 1000, pots: [{ id: 1, name: 'Viagem', balance: 300 }, { id: 2, name: 'IPVA', balance: 200 }] }]);
    fixture.detectChanges();
    expect(component.rowValue(component.accounts()[0])).toEqual(jasmine.objectContaining({ caption: 'disponível', negative: false }));
    expect(component.savedLine(component.accounts()[0])).toContain('em 2 cofrinhos');
    expect(component.totalBalance()).toBe(1000);
    expect(component.totalSaved()).toBe(500);
    expect((fixture.nativeElement as HTMLElement).querySelectorAll('.pot').length).toBe(2);
  });
});
