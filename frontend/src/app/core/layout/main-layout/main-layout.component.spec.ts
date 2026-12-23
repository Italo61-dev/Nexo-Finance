import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { MainLayoutComponent } from './main-layout.component';
import { AuthService } from '../../services/auth.service';
import { ThemeService } from '../../services/theme.service';
import { signal, computed } from '@angular/core';
import { Role } from '../../models/auth.models';
import { of } from 'rxjs';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { BudgetService } from '../../services/budget.service';
import { BudgetAlert } from '../../models/budget.models';
import { DueAlertService } from '../../services/due-alert.service';
import { ProfileService } from '../../services/profile.service';
import { DueAlert } from '../../models/due-alert.models';
import { CreditCardService } from '../../services/credit-card.service';
import { CreditCard } from '../../models/credit-card.models';
import { MatDialog } from '@angular/material/dialog';
import { InvoicesDialogComponent } from '../../../features/accounts/invoices-dialog.component';

describe('MainLayoutComponent', () => {
  let fixture: ComponentFixture<MainLayoutComponent>;
  let component: MainLayoutComponent;
  let authServiceSpy: jasmine.SpyObj<AuthService>;
  let themeServiceSpy: jasmine.SpyObj<ThemeService>;
  let router: Router;
  let budgetSpy: jasmine.SpyObj<BudgetService>;
  let dueSpy: jasmine.SpyObj<DueAlertService>;
  let profileSpy: jasmine.SpyObj<ProfileService>;
  let cardSpy: jasmine.SpyObj<CreditCardService>;
  let dialogSpy: jasmine.SpyObj<MatDialog>;
  let dueAlerts: DueAlert[] = [];

  const due = (kind: DueAlert['kind'], id: number, title: string, days: number, read = false): DueAlert => ({
    kind, referenceId: id, title, amount: 300, dueDate: '2026-12-20', daysUntilDue: days, stage: days < 0 ? 'OVERDUE' : 'SOON', read,
    accountId: kind === 'INVOICE' ? 9 : null, dueMonth: kind === 'INVOICE' ? '2026-12' : null, planningMonth: '2026-12'
  });

  const alert = (id: number, name: string, status: BudgetAlert['alertStatus'], read: boolean): BudgetAlert => ({
    id, userId: 1, categoryId: id, categoryName: name, referenceMonth: '2026-12', alertStatus: status,
    spentAmount: 100, reachedPercentage: status === 'EXCEEDED' ? 120 : 85, notifiedAt: '2026-12-17T10:00:00', read,
    createdAt: '2026-12-17T10:00:00', updatedAt: '2026-12-17T10:00:00'
  });

  const mockToken = signal<string | null>('fake-token');
  const mockRole = signal<Role | null>('ROLE_USER');
  const mockIsAdmin = computed(() => mockRole() === 'ROLE_ADMIN');
  const mockUserEmail = computed(() => 'cliente@nexo.com');
  const mockIsDarkMode = signal<boolean>(true);

  beforeEach(async () => {
    mockRole.set('ROLE_USER');
    mockIsDarkMode.set(true);

    authServiceSpy = jasmine.createSpyObj('AuthService', ['logout'], {
      token: mockToken,
      role: mockRole,
      isAdmin: mockIsAdmin,
      userEmail: mockUserEmail
    });

    themeServiceSpy = jasmine.createSpyObj('ThemeService', ['toggleTheme'], {
      isDarkMode: mockIsDarkMode
    });

    budgetSpy = jasmine.createSpyObj<BudgetService>('BudgetService', ['getAlerts', 'markAlertRead']);
    budgetSpy.getAlerts.and.returnValue(of([alert(1, 'Mercado', 'WARNING', false), alert(2, 'Lazer', 'EXCEEDED', true)]));
    budgetSpy.markAlertRead.and.callFake(id => of({ ...alert(id, 'x', 'WARNING', true) }));

    await TestBed.configureTestingModule({
      imports: [MainLayoutComponent],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: BudgetService, useValue: budgetSpy },
        { provide: AuthService, useValue: authServiceSpy },
        { provide: ThemeService, useValue: themeServiceSpy }
      ]
    }).compileComponents();

    dueSpy = jasmine.createSpyObj<DueAlertService>('DueAlertService', ['getAlerts', 'markRead']);
    dueSpy.getAlerts.and.callFake(() => of(dueAlerts));
    dueSpy.markRead.and.returnValue(of(void 0));
    cardSpy = jasmine.createSpyObj<CreditCardService>('CreditCardService', ['getCards']);
    cardSpy.getCards.and.returnValue(of([{ accountId: 9, name: 'Roxinho' } as CreditCard]));
    dialogSpy = jasmine.createSpyObj<MatDialog>('MatDialog', ['open']);
    dialogSpy.open.and.returnValue({ afterClosed: () => of(undefined) } as never);
    profileSpy = jasmine.createSpyObj<ProfileService>('ProfileService', ['getProfile']);
    profileSpy.getProfile.and.returnValue(of({ id: 1, name: 'Ana Lima', email: 'cliente@nexo.com', authProvider: 'LOCAL', hasPassword: true, createdAt: '2026-01-01T00:00:00' }));
    TestBed.overrideProvider(ProfileService, { useValue: profileSpy });
    TestBed.overrideProvider(DueAlertService, { useValue: dueSpy });
    TestBed.overrideProvider(CreditCardService, { useValue: cardSpy });
    TestBed.overrideProvider(MatDialog, { useValue: dialogSpy });
    router = TestBed.inject(Router);
    spyOn(router, 'navigate');

    fixture = TestBed.createComponent(MainLayoutComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  afterEach(() => (dueAlerts = []));

  it('deve ser instanciado corretamente com o layout padrão', () => {
    expect(component).toBeTruthy();
    expect(component.isSidebarCollapsed()).toBeFalse();
    expect(component.isMobileMenuOpen()).toBeFalse();
  });

  it('não deve exibir o link do Painel Admin quando o usuário for ROLE_USER', () => {
    mockRole.set('ROLE_USER');
    fixture.detectChanges();

    const adminLink = fixture.nativeElement.querySelector('.nav-admin-item');
    expect(adminLink).toBeNull();
  });

  it('deve exibir o link do Painel Admin quando o usuário for ROLE_ADMIN', () => {
    mockRole.set('ROLE_ADMIN');
    fixture.detectChanges();

    const adminLink = fixture.nativeElement.querySelector('.nav-admin-item');
    expect(adminLink).toBeTruthy();
    expect(adminLink.textContent).toContain('Painel Admin');
  });

  it('deve alternar o colapso da sidebar ao chamar toggleSidebarCollapse()', () => {
    expect(component.isSidebarCollapsed()).toBeFalse();

    component.toggleSidebarCollapse();
    expect(component.isSidebarCollapsed()).toBeTrue();

    component.toggleSidebarCollapse();
    expect(component.isSidebarCollapsed()).toBeFalse();
  });

  it('deve alternar o menu mobile com toggleMobileMenu() e fechar com closeMobileMenu()', () => {
    expect(component.isMobileMenuOpen()).toBeFalse();

    component.toggleMobileMenu();
    expect(component.isMobileMenuOpen()).toBeTrue();

    component.closeMobileMenu();
    expect(component.isMobileMenuOpen()).toBeFalse();
  });

  it('deve chamar themeService.toggleTheme() ao clicar no botão de tema', () => {
    const themeButton = fixture.nativeElement.querySelector('.theme-toggle-button');
    themeButton.click();

    expect(themeServiceSpy.toggleTheme).toHaveBeenCalled();
  });

  it('deve acionar logout e navegar para /login ao clicar no botão de logout', () => {
    const logoutButton = fixture.nativeElement.querySelector('.logout-button');
    logoutButton.click();

    expect(authServiceSpy.logout).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('mostra no sino quantos alertas de teto não foram lidos e marca como lido', () => {
    const bell = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.bell-button')!;
    expect(bell.querySelector('.bell-count')?.textContent?.trim()).toBe('1');
    expect(component.visibleAlerts().map(a => a.categoryName)).toEqual(['Mercado', 'Lazer']);

    component.alertStore.markRead(component.visibleAlerts()[0]);
    fixture.detectChanges();
    expect(budgetSpy.markAlertRead).toHaveBeenCalledWith(1);
    expect(bell.querySelector('.bell-count')).toBeNull();
  });

  it('mostra a barra de baixo com Início, Lançamentos, Tetos, Carteira e Menu, e o Menu abre a lateral', () => {
    const el = fixture.nativeElement as HTMLElement;
    const labels = Array.from(el.querySelectorAll('.bottom-nav .bottom-label')).map(n => n.textContent?.trim());
    expect(labels).toEqual(['Início', 'Lançamentos', 'Tetos', 'Carteira', 'Menu']);
    el.querySelector<HTMLButtonElement>('.bottom-nav button.bottom-item')!.click();
    fixture.detectChanges();
    expect(component.isMobileMenuOpen()).toBeTrue();
  });

  describe('avisos de vencimento (#129)', () => {
    function reload(list: DueAlert[]): void {
      dueAlerts = list;
      component.refreshAlerts();
      fixture.detectChanges();
    }

    const bellCount = () => (fixture.nativeElement as HTMLElement).querySelector('.bell-count')?.textContent?.trim();

    it('o sino soma tetos e vencimentos não lidos; vencidos aparecem primeiro', () => {
      reload([due('BILL', 1, 'Luz', 2), due('INVOICE', 5, 'Fatura Roxinho', -1), due('BILL', 2, 'Água', 0, true)]);
      expect(bellCount()).toBe('3');
      expect(component.visibleDue().map(d => component.dueMessage(d))).toEqual(['Fatura Roxinho venceu ontem', 'Luz vence em 2 dias', 'Água vence hoje']);
      expect(component.dueMeta(component.visibleDue()[0]).replace(/\s/g, ' ')).toBe('Fatura · R$ 300,00');
    });

    it('marcar como lido avisa o servidor e baixa a contagem', () => {
      reload([due('BILL', 1, 'Luz', 2)]);
      component.dueStore.markRead(component.visibleDue()[0]);
      fixture.detectChanges();
      expect(dueSpy.markRead).toHaveBeenCalledWith([jasmine.objectContaining({ kind: 'BILL', referenceId: 1, dueDate: '2026-12-20' })]);
      expect(bellCount()).toBe('1');
    });

    it('"Marcar todos como lidos" vale para tetos e vencimentos', () => {
      reload([due('BILL', 1, 'Luz', 2), due('INVOICE', 5, 'Fatura Roxinho', 1)]);
      component.markAllRead();
      fixture.detectChanges();
      expect(dueSpy.markRead).toHaveBeenCalledTimes(1);
      expect(budgetSpy.markAlertRead).toHaveBeenCalledWith(1);
      expect(bellCount()).toBeUndefined();
    });

    it('conta a pagar abre os lançamentos do mês; fatura abre a fatura do cartão', () => {
      reload([due('BILL', 1, 'Luz', 2), due('INVOICE', 5, 'Fatura Roxinho', 1)]);
      component.openDue(dueAlerts[0]);
      expect(router.navigate).toHaveBeenCalledWith(['/transactions'], { queryParams: { month: '2026-12' } });
      component.openDue(dueAlerts[1]);
      expect(dialogSpy.open).toHaveBeenCalledWith(InvoicesDialogComponent, jasmine.objectContaining({
        data: { card: jasmine.objectContaining({ accountId: 9 }), dueMonth: '2026-12' }
      }));
    });

    it('quando paga, o aviso some no próximo refresh', () => {
      reload([due('BILL', 1, 'Luz', 2)]);
      reload([]);
      expect(component.visibleDue()).toEqual([]);
      expect(bellCount()).toBe('1');
    });
  });

  it('o pé do menu mostra nome, e-mail e iniciais, e leva ao perfil (#136)', () => {
    const link = (fixture.nativeElement as HTMLElement).querySelector<HTMLAnchorElement>('a.user-summary')!;
    expect(link.getAttribute('href')).toBe('/profile');
    expect(link.textContent).toContain('Ana Lima');
    expect(link.textContent).toContain('cliente@nexo.com');
    expect(link.querySelector('.user-initials')?.textContent?.trim()).toBe('AL');
  });

  it('ao sair, esquece o perfil', () => {
    component.onLogout();
    expect(component.profileStore.profile()).toBeNull();
  });
});
