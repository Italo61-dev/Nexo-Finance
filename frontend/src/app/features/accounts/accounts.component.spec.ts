import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter, Router } from '@angular/router';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Subject, of, throwError } from 'rxjs';
import { AccountsComponent } from './accounts.component';
import { AccountService } from '../../core/services/account.service';
import { AuthService } from '../../core/services/auth.service';
import { FinancialAccount } from '../../core/models/account.models';
import { AccountFormDialogData } from './account-form-dialog.component';
import { DIALOG_UNAUTHORIZED } from '../categories/category-form-dialog.component';

describe('AccountsComponent', () => {
  let fixture: ComponentFixture<AccountsComponent>;
  let component: AccountsComponent;
  let accountServiceSpy: jasmine.SpyObj<AccountService>;
  let authServiceSpy: jasmine.SpyObj<AuthService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;
  let snackBarSpy: jasmine.SpyObj<MatSnackBar>;
  let snackAction: Subject<void>;
  let router: Router;

  const now = '2026-12-01T10:00:00';
  const nubank: FinancialAccount = { id: 1, userId: 5, name: 'Nubank', institution: 'Nu Pagamentos', type: 'CHECKING', active: true, createdAt: now, updatedAt: now };
  const poupanca: FinancialAccount = { id: 2, userId: 5, name: 'Poupança', institution: 'Caixa', type: 'SAVINGS', active: true, createdAt: now, updatedAt: now };
  const carteira: FinancialAccount = { id: 3, userId: 5, name: 'Carteira', institution: null, type: 'WALLET', active: true, createdAt: now, updatedAt: now };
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

    await TestBed.configureTestingModule({
      imports: [AccountsComponent],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: AccountService, useValue: accountServiceSpy },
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
    expect(component.typeChips().map(c => c.label)).toEqual(['Todas', 'Conta corrente', 'Poupança', 'Carteira']);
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
    expect(text()).toContain('Cadastre sua primeira conta');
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
    expect(confirm.message).toContain('nunca foi usada');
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
});
