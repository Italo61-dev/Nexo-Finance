import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { SwipeAction, SwipeRowComponent, SwipeRowCoordinator } from './swipe-row.component';

const ACTIONS: SwipeAction[] = [
  { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' },
  { id: 'delete', label: 'Excluir', icon: 'delete', tone: 'danger' }
];

@Component({
  standalone: true,
  imports: [SwipeRowComponent],
  template: `
    <nexo-swipe-row [actions]="actions()" label="Pets" (action)="last = $event">
      <button type="button" class="content-btn" (click)="clicks = clicks + 1">Pets</button>
    </nexo-swipe-row>
    <nexo-swipe-row [actions]="actions()" label="Lazer"><span>Lazer</span></nexo-swipe-row>
  `
})
class HostComponent {
  readonly actions = signal<SwipeAction[]>(ACTIONS);
  last: string | null = null;
  clicks = 0;
}

@Component({
  standalone: true,
  imports: [SwipeRowComponent],
  template: `<nexo-swipe-row [actions]="actions" label="Mercado" [hoverActions]="false"><span>Mercado</span></nexo-swipe-row>`
})
class NoHoverHostComponent {
  readonly actions = ACTIONS;
}

describe('SwipeRowComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let host: HostComponent;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [HostComponent], providers: [provideNoopAnimations()] });
    TestBed.inject(SwipeRowCoordinator).openRowId.set(null);
    fixture = TestBed.createComponent(HostComponent);
    host = fixture.componentInstance;
    fixture.detectChanges();
  });

  function surfaces(): HTMLElement[] {
    return Array.from(fixture.nativeElement.querySelectorAll('.swipe-surface'));
  }

  function rows(): HTMLElement[] {
    return Array.from(fixture.nativeElement.querySelectorAll('.swipe-row'));
  }

  function drag(surface: HTMLElement, dx: number): void {
    const base = { pointerId: 1, bubbles: true, button: 0 };
    surface.dispatchEvent(new PointerEvent('pointerdown', { ...base, clientX: 300, clientY: 20 }));
    for (let step = 1; step <= 5; step++) {
      surface.dispatchEvent(new PointerEvent('pointermove', { ...base, clientX: 300 + (dx * step) / 5, clientY: 21 }));
    }
    surface.dispatchEvent(new PointerEvent('pointerup', { ...base, clientX: 300 + dx, clientY: 21 }));
    fixture.detectChanges();
  }

  it('abre ao deslizar para a esquerda além da metade das ações', () => {
    drag(surfaces()[0], -120);
    expect(rows()[0].classList).toContain('is-open');
    expect(surfaces()[0].style.transform).toContain('-152px');
  });

  it('volta ao lugar quando o deslize é curto', () => {
    drag(surfaces()[0], -40);
    expect(rows()[0].classList).not.toContain('is-open');
    expect(surfaces()[0].style.transform).toContain('translate3d(0px');
  });

  it('ignora movimento vertical (rolagem da lista)', () => {
    const surface = surfaces()[0];
    const base = { pointerId: 1, bubbles: true, button: 0 };
    surface.dispatchEvent(new PointerEvent('pointerdown', { ...base, clientX: 300, clientY: 20 }));
    surface.dispatchEvent(new PointerEvent('pointermove', { ...base, clientX: 290, clientY: 120 }));
    surface.dispatchEvent(new PointerEvent('pointermove', { ...base, clientX: 150, clientY: 200 }));
    surface.dispatchEvent(new PointerEvent('pointerup', { ...base, clientX: 150, clientY: 200 }));
    fixture.detectChanges();
    expect(rows()[0].classList).not.toContain('is-open');
  });

  it('mantém apenas uma linha aberta por vez', () => {
    drag(surfaces()[0], -120);
    drag(surfaces()[1], -120);
    expect(rows()[0].classList).not.toContain('is-open');
    expect(rows()[1].classList).toContain('is-open');
  });

  it('emite a ação tocada e fecha a linha', () => {
    drag(surfaces()[0], -120);
    const deleteButton = rows()[0].querySelector('.tone-danger') as HTMLButtonElement;
    deleteButton.click();
    fixture.detectChanges();

    expect(host.last).toBe('delete');
    expect(rows()[0].classList).not.toContain('is-open');
  });

  it('não dispara o clique do conteúdo ao terminar o deslize e fecha ao tocar na linha aberta', () => {
    drag(surfaces()[0], -120);
    const content = fixture.nativeElement.querySelector('.content-btn') as HTMLButtonElement;
    content.click();
    expect(host.clicks).toBe(0);

    content.click();
    fixture.detectChanges();
    expect(host.clicks).toBe(0);
    expect(rows()[0].classList).not.toContain('is-open');

    content.click();
    expect(host.clicks).toBe(1);
  });

  it('oferece as ações também pelo botão de mais opções (teclado e leitores de tela)', () => {
    const more = fixture.nativeElement.querySelector('.more-btn') as HTMLButtonElement;
    expect(more.getAttribute('aria-label')).toBe('Mais opções de Pets');
  });

  it('no computador, as ações também ficam direto na linha', () => {
    const inline = fixture.nativeElement.querySelector('nexo-swipe-row').querySelectorAll('.inline-action') as NodeListOf<HTMLButtonElement>;
    expect(inline.length).toBe(host.actions().length);
    inline[inline.length - 1].click();
    expect(host.last).toBe(host.actions()[host.actions().length - 1].id);
  });

  it('com hoverActions desligado, não põe as ações por cima da linha, mas ainda desliza', () => {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ imports: [NoHoverHostComponent], providers: [provideNoopAnimations()] });
    const other = TestBed.createComponent(NoHoverHostComponent);
    other.detectChanges();
    const el = other.nativeElement as HTMLElement;
    expect(el.querySelector('.inline-actions')).toBeNull();
    expect(el.querySelectorAll('.swipe-action').length).toBe(2);
  });

  it('sem ações não mostra botões nem permite deslizar', () => {
    host.actions.set([]);
    fixture.detectChanges();
    drag(surfaces()[0], -120);

    expect(fixture.nativeElement.querySelector('.more-btn')).toBeNull();
    expect(fixture.nativeElement.querySelector('.inline-action')).toBeNull();
    expect(rows()[0].classList).not.toContain('is-open');
  });

  it('deslizar até abrir marca a dica como vista', () => {
    const coordinator = TestBed.inject(SwipeRowCoordinator);
    spyOn(coordinator, 'markSwiped');
    drag(surfaces()[0], -40);
    expect(coordinator.markSwiped).not.toHaveBeenCalled();
    drag(surfaces()[0], -120);
    expect(coordinator.markSwiped).toHaveBeenCalled();
  });
});

@Component({
  standalone: true,
  imports: [SwipeRowComponent],
  template: `
    <nexo-swipe-row [actions]="actions" label="Mercado" [hint]="true"><span>Mercado</span></nexo-swipe-row>
    <nexo-swipe-row [actions]="actions" label="Farmácia"><span>Farmácia</span></nexo-swipe-row>
  `
})
class HintHostComponent {
  readonly actions = ACTIONS;
}

describe('SwipeRowComponent: dica de deslizar', () => {
  function setup(shouldHint: boolean): ComponentFixture<HintHostComponent> {
    TestBed.configureTestingModule({ imports: [HintHostComponent], providers: [provideNoopAnimations()] });
    const coordinator = TestBed.inject(SwipeRowCoordinator);
    coordinator.openRowId.set(null);
    spyOn(coordinator, 'shouldHint').and.returnValue(shouldHint);
    const fixture = TestBed.createComponent(HintHostComponent);
    fixture.detectChanges();
    return fixture;
  }

  const transforms = (fixture: ComponentFixture<HintHostComponent>) =>
    Array.from<HTMLElement>(fixture.nativeElement.querySelectorAll('.swipe-surface')).map(el => el.style.transform);

  it('a linha com dica anda um pouco, mostra a ação e volta; as outras ficam paradas', fakeAsync(() => {
    const fixture = setup(true);
    tick(700);
    fixture.detectChanges();
    expect(transforms(fixture)[0]).toContain('-64px');
    expect(transforms(fixture)[1]).toContain('translate3d(0px');
    expect(fixture.nativeElement.querySelector('.swipe-row').classList).toContain('is-peeking');

    tick(800);
    fixture.detectChanges();
    expect(transforms(fixture)[0]).toContain('translate3d(0px');
    tick(500);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.swipe-row').classList).not.toContain('is-peeking');
  }));

  it('depois que a pessoa já deslizou (ou no computador), não mostra a dica', fakeAsync(() => {
    const fixture = setup(false);
    tick(2000);
    fixture.detectChanges();
    expect(transforms(fixture)[0]).toContain('translate3d(0px');
    expect(fixture.nativeElement.querySelector('.is-peeking')).toBeNull();
  }));
});
