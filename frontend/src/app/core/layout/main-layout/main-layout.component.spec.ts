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

describe('MainLayoutComponent', () => {
  let fixture: ComponentFixture<MainLayoutComponent>;
  let component: MainLayoutComponent;
  let authServiceSpy: jasmine.SpyObj<AuthService>;
  let themeServiceSpy: jasmine.SpyObj<ThemeService>;
  let router: Router;
  let budgetSpy: jasmine.SpyObj<BudgetService>;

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

    router = TestBed.inject(Router);
    spyOn(router, 'navigate');

    fixture = TestBed.createComponent(MainLayoutComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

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
});
