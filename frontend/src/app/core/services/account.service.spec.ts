import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AccountService } from './account.service';

describe('AccountService', () => {
  let service: AccountService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(AccountService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lista só as ativas por padrão', () => {
    service.getAccounts().subscribe();
    const req = http.expectOne('/api/v1/accounts');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.has('includeInactive')).toBeFalse();
    req.flush([]);
  });

  it('inclui as arquivadas quando pedido', () => {
    service.getAccounts({ includeArchived: true }).subscribe();
    const req = http.expectOne(r => r.url === '/api/v1/accounts');
    expect(req.request.params.get('includeInactive')).toBe('true');
    req.flush([]);
  });

  it('cria e edita com o corpo esperado', () => {
    const body = { name: 'Nubank', institution: 'Nu', type: 'CHECKING' as const };
    service.createAccount(body).subscribe();
    const create = http.expectOne('/api/v1/accounts');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toEqual(body);
    create.flush({});

    service.updateAccount(3, body).subscribe();
    const update = http.expectOne('/api/v1/accounts/3');
    expect(update.request.method).toBe('PUT');
    update.flush({});
  });

  it('arquiva, restaura e exclui de vez nas rotas certas', () => {
    service.archiveAccount(3).subscribe();
    const archive = http.expectOne('/api/v1/accounts/3');
    expect(archive.request.method).toBe('DELETE');
    archive.flush(null);

    service.restoreAccount(3).subscribe();
    const restore = http.expectOne('/api/v1/accounts/3/reactivate');
    expect(restore.request.method).toBe('PUT');
    restore.flush({});

    service.deleteAccountPermanently(3).subscribe();
    const remove = http.expectOne('/api/v1/accounts/3/permanent');
    expect(remove.request.method).toBe('DELETE');
    remove.flush(null);
  });
});
