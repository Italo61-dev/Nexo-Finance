import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter, Router } from '@angular/router';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { MatSnackBar } from '@angular/material/snack-bar';
import { of, throwError } from 'rxjs';
import { ProfileComponent } from './profile.component';
import { ProfileService } from '../../core/services/profile.service';
import { ProfileStore } from '../../core/services/profile.store';
import { AuthService } from '../../core/services/auth.service';
import { Profile, initials, isStrongPassword } from '../../core/models/profile.models';

describe('ProfileComponent', () => {
  let fixture: ComponentFixture<ProfileComponent>;
  let component: ProfileComponent;
  let serviceSpy: jasmine.SpyObj<ProfileService>;
  let snackSpy: jasmine.SpyObj<MatSnackBar>;
  let authSpy: jasmine.SpyObj<AuthService>;

  const local: Profile = { id: 1, name: 'Ana Lima', email: 'ana@nexo.com', authProvider: 'LOCAL', hasPassword: true, createdAt: '2026-03-10T10:00:00' };

  function setup(profile: Profile | null = local): void {
    serviceSpy = jasmine.createSpyObj<ProfileService>('ProfileService', ['getProfile', 'updateName', 'changePassword']);
    serviceSpy.getProfile.and.returnValue(profile ? of(profile) : throwError(() => new HttpErrorResponse({ status: 500 })));
    snackSpy = jasmine.createSpyObj<MatSnackBar>('MatSnackBar', ['open']);
    authSpy = jasmine.createSpyObj<AuthService>('AuthService', ['logout']);
    TestBed.configureTestingModule({
      imports: [ProfileComponent],
      providers: [
        provideRouter([]),
        provideNoopAnimations(),
        { provide: ProfileService, useValue: serviceSpy },
        { provide: AuthService, useValue: authSpy }
      ]
    });
    TestBed.overrideProvider(MatSnackBar, { useValue: snackSpy });
    fixture = TestBed.createComponent(ProfileComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => (el().textContent ?? '').replace(/\s+/g, ' ');
  const type = (selector: string, value: string) => {
    const input = el().querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };
  const button = (label: string) =>
    Array.from(el().querySelectorAll<HTMLButtonElement>('button.submit-btn')).find(b => b.textContent?.includes(label))!;

  it('mostra nome, e-mail, iniciais e como a pessoa entra', () => {
    setup();
    expect(text()).toContain('Ana Lima');
    expect(text()).toContain('ana@nexo.com');
    expect(text()).toContain('Entra com e-mail e senha');
    expect(el().querySelector('.avatar')?.textContent?.trim()).toBe('AL');
    expect(el().querySelector<HTMLInputElement>('#profileEmail')!.readOnly).toBeTrue();
  });

  it('salva o nome novo e atualiza o menu', () => {
    setup();
    expect(button('Salvar nome').disabled).toBeTrue();
    serviceSpy.updateName.and.returnValue(of({ ...local, name: 'Ana Souza' }));
    type('#profileName', '  Ana Souza ');
    button('Salvar nome').click();
    fixture.detectChanges();
    expect(serviceSpy.updateName).toHaveBeenCalledWith('Ana Souza');
    expect(TestBed.inject(ProfileStore).profile()?.name).toBe('Ana Souza');
    expect(snackSpy.open).toHaveBeenCalledWith('Nome atualizado.', 'OK', jasmine.anything());
  });

  it('não aceita nome muito curto', () => {
    setup();
    type('#profileName', 'A');
    component.saveName();
    fixture.detectChanges();
    expect(serviceSpy.updateName).not.toHaveBeenCalled();
    expect(text()).toContain('O nome deve ter entre 2 e 150 caracteres');
  });

  it('só libera a troca com a senha atual, uma nova forte e a confirmação igual', () => {
    setup();
    const save = () => button('Trocar senha');
    type('#newPassword', 'fraca');
    expect(el().querySelectorAll('.rules li.ok').length).toBe(1);
    expect(save().disabled).toBeTrue();
    type('#newPassword', 'Nova@1234');
    expect(el().querySelectorAll('.rules li.ok').length).toBe(5);
    type('#confirmPassword', 'Nova@123');
    expect(text()).toContain('As senhas não são iguais');
    type('#confirmPassword', 'Nova@1234');
    expect(save().disabled).toBeTrue();
    type('#currentPassword', 'Atual@123');
    expect(save().disabled).toBeFalse();

    serviceSpy.changePassword.and.returnValue(of(void 0));
    save().click();
    fixture.detectChanges();
    expect(serviceSpy.changePassword).toHaveBeenCalledWith('Atual@123', 'Nova@1234');
    expect(component.newPassword()).toBe('');
    expect(snackSpy.open).toHaveBeenCalledWith('Senha alterada.', 'OK', jasmine.anything());
  });

  it('mostra o erro do servidor quando a senha atual está errada', () => {
    setup();
    serviceSpy.changePassword.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { status: 400, error: 'Bad Request', message: 'A senha atual está incorreta.' } })));
    type('#currentPassword', 'Errada@1');
    type('#newPassword', 'Nova@1234');
    type('#confirmPassword', 'Nova@1234');
    button('Trocar senha').click();
    fixture.detectChanges();
    expect(text()).toContain('A senha atual está incorreta.');
    expect(authSpy.logout).not.toHaveBeenCalled();
  });

  it('quem entrou com o Google cria a senha sem pedir a atual', () => {
    setup({ ...local, authProvider: 'GOOGLE', hasPassword: false });
    expect(el().querySelector('#currentPassword')).toBeNull();
    expect(text()).toContain('Entrou com o Google');
    expect(text()).toContain('Criar senha');
    serviceSpy.changePassword.and.returnValue(of(void 0));
    type('#newPassword', 'Nova@1234');
    type('#confirmPassword', 'Nova@1234');
    button('Criar senha').click();
    fixture.detectChanges();
    expect(serviceSpy.changePassword).toHaveBeenCalledWith(null, 'Nova@1234');
    expect(component.profile()?.hasPassword).toBeTrue();
    expect(text()).toContain('Trocar senha');
  });

  it('sessão expirada volta para o login', () => {
    serviceSpy = jasmine.createSpyObj<ProfileService>('ProfileService', ['getProfile']);
    setup();
    const router = TestBed.inject(Router);
    spyOn(router, 'navigate').and.resolveTo(true);
    serviceSpy.getProfile.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    component.load();
    expect(authSpy.logout).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
  });

  it('se não carregar, oferece tentar de novo', () => {
    setup(null);
    expect(text()).toContain('Não foi possível carregar o perfil.');
    expect(text()).toContain('Tentar novamente');
  });

  it('regras e iniciais', () => {
    expect(isStrongPassword('Nova@1234')).toBeTrue();
    expect(isStrongPassword('nova@1234')).toBeFalse();
    expect(initials('  maria  da  silva ')).toBe('MS');
    expect(initials('Ana')).toBe('A');
  });
});
