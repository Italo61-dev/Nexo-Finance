import {
  AfterViewInit,
  Component,
  ElementRef,
  Injectable,
  OnDestroy,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';

export type SwipeActionTone = 'primary' | 'warning' | 'danger' | 'success';

export interface SwipeAction {
  id: string;
  label: string;
  icon: string;
  tone: SwipeActionTone;
}

const HINT_DONE_KEY = 'nexo_swipe_hint_done';

/** Garante que apenas uma linha fique aberta por vez na tela. */
@Injectable({ providedIn: 'root' })
export class SwipeRowCoordinator {
  readonly openRowId = signal<number | null>(null);
  private sequence = 0;

  nextId(): number {
    return ++this.sequence;
  }

  /**
   * Dica de deslizar: só em tela de toque, sem "reduzir movimento",
   * e até a pessoa deslizar uma linha pela primeira vez.
   */
  shouldHint(): boolean {
    if (typeof window === 'undefined' || !window.matchMedia) return false;
    if (!window.matchMedia('(hover: none) and (pointer: coarse)').matches) return false;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return false;
    try {
      return localStorage.getItem(HINT_DONE_KEY) !== '1';
    } catch {
      return false;
    }
  }

  markSwiped(): void {
    try {
      localStorage.setItem(HINT_DONE_KEY, '1');
    } catch {
      // Sem localStorage, a dica só volta a aparecer.
    }
  }
}

const ACTION_WIDTH = 76;
/** Quanto a linha anda na dica: o bastante para ver a primeira ação. */
const HINT_OFFSET = 64;
const DIRECTION_LOCK_THRESHOLD = 8;

/**
 * Linha de lista com ações reveladas ao deslizar para a esquerda (touch, caneta ou mouse).
 * As mesmas ações ficam disponíveis no botão "mais opções" para teclado e leitores de tela.
 */
@Component({
  selector: 'nexo-swipe-row',
  standalone: true,
  imports: [MatIconModule, MatMenuModule, MatTooltipModule],
  template: `
    <div class="swipe-row" [class.is-open]="isOpen()" [class.is-dragging]="dragging()" [class.is-peeking]="peeking()">
      @if (actions().length && !disabled()) {
        <div class="swipe-actions" [style.width.px]="actionsWidth()" [attr.aria-hidden]="!isOpen()">
          @for (action of actions(); track action.id) {
            <button
              type="button"
              class="swipe-action"
              [class]="'swipe-action tone-' + action.tone"
              [attr.tabindex]="isOpen() ? 0 : -1"
              (click)="trigger(action)"
            >
              <mat-icon>{{ action.icon }}</mat-icon>
              <span>{{ action.label }}</span>
            </button>
          }
        </div>
      }

      <div
        #surface
        class="swipe-surface"
        [style.transform]="'translate3d(' + offset() + 'px, 0, 0)'"
        (pointerdown)="onPointerDown($event)"
        (pointermove)="onPointerMove($event)"
        (pointerup)="onPointerUp($event)"
        (pointercancel)="onPointerCancel()"
      >
        <div class="swipe-content"><ng-content></ng-content></div>

        @if (actions().length && !disabled()) {
          <!-- Computador: ações direto na linha, aparecem ao passar o mouse -->
          @if (hoverActions()) {
          <!-- Faixa que cobre o lado direito da linha (valor, selos), com as ações numa pílula -->
          <div class="inline-actions" role="group" [attr.aria-label]="'Ações de ' + label()">
            <div class="inline-pill">
            @for (action of actions(); track action.id) {
              <button
                type="button"
                [class]="'inline-action tone-' + action.tone"
                [attr.aria-label]="action.label + ' ' + label()"
                [matTooltip]="action.label"
                matTooltipPosition="above"
                (pointerdown)="$event.stopPropagation()"
                (click)="trigger(action)"
              >
                <mat-icon>{{ action.icon }}</mat-icon>
              </button>
            }
            </div>
          </div>
          }
          <button
            type="button"
            class="more-btn"
            [matMenuTriggerFor]="menu"
            [attr.aria-label]="'Mais opções de ' + label()"
            (pointerdown)="$event.stopPropagation()"
          >
            <mat-icon>more_vert</mat-icon>
          </button>
          <mat-menu #menu="matMenu" xPosition="before">
            @for (action of actions(); track action.id) {
              <button mat-menu-item type="button" [class]="'menu-tone-' + action.tone" (click)="trigger(action)">
                <mat-icon>{{ action.icon }}</mat-icon>
                <span>{{ action.label }}</span>
              </button>
            }
          </mat-menu>
        }
      </div>
    </div>
  `,
  styles: [`
    /* Cor da linha: quem usa pode trocar com --swipe-row-bg (ex.: subcategorias) */
    :host { display: block; --swipe-row-bg: var(--nexo-surface); }
    .swipe-row {
      position: relative;
      overflow: hidden;
      background: var(--swipe-row-bg);
    }
    /* Fechada, a camada de ações fica escondida: sem isso, um fio dela aparece na borda
       quando a largura muda (ex.: abrir ou recolher a barra lateral). Ao fechar, some só
       depois que a linha volta ao lugar. */
    .swipe-actions {
      position: absolute;
      inset: 0 0 0 auto;
      display: flex;
      visibility: hidden;
      transition: visibility 0s linear 0.22s;
    }
    .is-open .swipe-actions,
    .is-dragging .swipe-actions,
    .is-peeking .swipe-actions {
      visibility: visible;
      transition: none;
    }
    .swipe-action {
      flex: 1;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 4px;
      border: none;
      color: #fff;
      font: inherit;
      font-size: 11px;
      font-weight: 700;
      cursor: pointer;
    }
    .swipe-action mat-icon { font-size: 22px; width: 22px; height: 22px; }
    .swipe-action:focus-visible { outline: 2px solid #fff; outline-offset: -4px; }
    .tone-primary { background: var(--nexo-info-fill); }
    .tone-warning { background: var(--nexo-warning-fill); }
    .tone-danger { background: var(--nexo-danger-fill); }
    .tone-success { background: var(--nexo-primary-fill); }
    .swipe-surface {
      position: relative;
      display: flex;
      align-items: center;
      background: var(--swipe-row-bg);
      touch-action: pan-y;
      user-select: none;
      transition: transform 0.22s cubic-bezier(0.2, 0.8, 0.2, 1);
      will-change: transform;
    }
    .is-dragging .swipe-surface { transition: none; }
    .is-peeking .swipe-surface { transition: transform 0.45s cubic-bezier(0.3, 0.7, 0.2, 1); }
    .swipe-content { flex: 1; min-width: 0; }
    .more-btn {
      flex-shrink: 0;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 40px;
      height: 40px;
      margin-right: 4px;
      border: none;
      border-radius: var(--nexo-radius-full);
      background: transparent;
      color: var(--nexo-text-muted);
      cursor: pointer;
    }
    .more-btn:hover { background: var(--nexo-surface-hover); color: var(--nexo-text-primary); }
    .more-btn:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: -2px; }
    .inline-actions {
      position: absolute;
      top: 0;
      right: 0;
      bottom: 0;
      z-index: 1;
      display: none;
      align-items: center;
      padding: 0 12px 0 40px;
      /* Esconde o que está embaixo (valor, selos) com uma transição suave, na cor da própria linha */
      background: linear-gradient(90deg, transparent, var(--swipe-row-bg) 32px);
      opacity: 0;
      transition: opacity 0.16s ease;
      pointer-events: none;
    }
    .inline-pill {
      display: flex;
      align-items: center;
      gap: 2px;
      padding: 3px;
      border-radius: 12px;
      background: var(--nexo-surface-secondary);
      border: 1px solid var(--nexo-border-subtle);
      box-shadow: 0 6px 18px rgba(0, 0, 0, 0.18);
      transform: translateX(6px);
      transition: transform 0.16s ease;
    }
    .inline-action {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 34px;
      height: 34px;
      border: none;
      border-radius: 9px;
      background: transparent;
      color: var(--nexo-text-secondary);
      cursor: pointer;
      transition: background 0.14s ease, color 0.14s ease;
    }
    .inline-action mat-icon { font-size: 19px; width: 19px; height: 19px; }
    .inline-action.tone-primary:hover { color: var(--nexo-info-text); background: var(--nexo-info-bg); }
    .inline-action.tone-warning:hover { color: var(--nexo-warning-text); background: var(--nexo-warning-bg); }
    .inline-action.tone-danger:hover { color: var(--nexo-danger-text); background: var(--nexo-danger-bg); }
    .inline-action.tone-success:hover { color: var(--nexo-primary-text); background: var(--nexo-success-bg); }
    .inline-action:focus-visible { outline: 2px solid var(--nexo-primary); outline-offset: 1px; }
    /* Mouse: troca os três pontinhos pelas ações na linha */
    @media (hover: hover) and (pointer: fine) {
      .inline-actions { display: flex; }
      .more-btn { display: none; }
      .swipe-surface:hover .inline-actions,
      .swipe-surface:focus-within .inline-actions {
        opacity: 1;
        pointer-events: auto;
      }
      .swipe-surface:hover .inline-pill,
      .swipe-surface:focus-within .inline-pill {
        transform: none;
      }
    }
    /* Em telas de toque o gesto é o caminho principal: o botão fica só para leitores de tela. */
    @media (hover: none) and (pointer: coarse) {
      .more-btn {
        position: absolute;
        width: 1px;
        height: 1px;
        margin: -1px;
        padding: 0;
        overflow: hidden;
        clip: rect(0 0 0 0);
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .swipe-surface { transition: none; }
    }
  `]
})
export class SwipeRowComponent implements AfterViewInit, OnDestroy {
  readonly actions = input<SwipeAction[]>([]);
  readonly disabled = input(false);
  /** Nome do item, usado nos rótulos acessíveis. */
  readonly label = input('item');
  /**
   * No computador, mostra as ações por cima da linha ao passar o mouse. Desligue em listas estreitas
   * em que tocar na linha já abre as ações (ex.: detalhe da compra na fatura).
   */
  readonly hoverActions = input(true);
  /** Mostra a dica de deslizar nesta linha (use na primeira da lista). */
  readonly hint = input(false);
  readonly action = output<string>();

  private readonly coordinator = inject(SwipeRowCoordinator);
  private readonly surface = viewChild.required<ElementRef<HTMLElement>>('surface');
  private readonly rowId = this.coordinator.nextId();

  readonly offset = signal(0);
  readonly dragging = signal(false);
  readonly peeking = signal(false);
  private hintTimers: ReturnType<typeof setTimeout>[] = [];
  readonly actionsWidth = computed(() => this.actions().length * ACTION_WIDTH);
  readonly isOpen = computed(() => this.coordinator.openRowId() === this.rowId);

  private startX = 0;
  private startY = 0;
  private startOffset = 0;
  private pointerId: number | null = null;
  private direction: 'none' | 'horizontal' | 'vertical' = 'none';
  private suppressClick = false;
  private readonly clickGuard = (event: Event) => {
    if (this.suppressClick) {
      event.stopPropagation();
      event.preventDefault();
      this.suppressClick = false;
    } else if (this.isOpen()) {
      event.stopPropagation();
      event.preventDefault();
      this.close();
    }
  };

  constructor() {
    effect(() => {
      if (this.peeking()) return;
      if (!this.isOpen() && !this.dragging()) {
        this.offset.set(0);
      } else if (this.isOpen() && !this.dragging()) {
        this.offset.set(-this.actionsWidth());
      }
    });
  }

  ngAfterViewInit(): void {
    this.surface().nativeElement.addEventListener('click', this.clickGuard, true);
    if (this.hint() && this.actions().length && !this.disabled() && this.coordinator.shouldHint()) {
      this.playHint();
    }
  }

  ngOnDestroy(): void {
    this.stopHint();
    this.surface().nativeElement.removeEventListener('click', this.clickGuard, true);
    if (this.isOpen()) this.coordinator.openRowId.set(null);
  }

  /** A linha anda um pouco para a esquerda, mostra a primeira ação e volta. */
  private playHint(): void {
    const width = Math.min(HINT_OFFSET, this.actionsWidth());
    this.hintTimers = [
      setTimeout(() => {
        this.peeking.set(true);
        this.offset.set(-width);
      }, 700),
      setTimeout(() => this.offset.set(0), 1500),
      setTimeout(() => this.peeking.set(false), 2000)
    ];
  }

  private stopHint(): void {
    this.hintTimers.forEach(clearTimeout);
    this.hintTimers = [];
    if (this.peeking()) {
      this.peeking.set(false);
      this.offset.set(this.isOpen() ? -this.actionsWidth() : 0);
    }
  }

  onPointerDown(event: PointerEvent): void {
    if (this.disabled() || !this.actions().length || event.button > 0) return;
    this.stopHint();
    this.pointerId = event.pointerId;
    this.startX = event.clientX;
    this.startY = event.clientY;
    this.startOffset = this.offset();
    this.direction = 'none';
  }

  onPointerMove(event: PointerEvent): void {
    if (this.pointerId !== event.pointerId) return;
    const dx = event.clientX - this.startX;
    const dy = event.clientY - this.startY;

    if (this.direction === 'none') {
      if (Math.abs(dx) < DIRECTION_LOCK_THRESHOLD && Math.abs(dy) < DIRECTION_LOCK_THRESHOLD) return;
      this.direction = Math.abs(dx) > Math.abs(dy) ? 'horizontal' : 'vertical';
      if (this.direction === 'horizontal') {
        this.dragging.set(true);
        this.surface().nativeElement.setPointerCapture?.(event.pointerId);
      }
    }
    if (this.direction !== 'horizontal') return;

    const max = this.actionsWidth();
    let next = this.startOffset + dx;
    if (next > 0) next = next * 0.2;
    if (next < -max) next = -max + (next + max) * 0.2;
    this.offset.set(next);
  }

  onPointerUp(event: PointerEvent): void {
    if (this.pointerId !== event.pointerId) return;
    const wasHorizontal = this.direction === 'horizontal';
    this.pointerId = null;
    this.direction = 'none';
    if (!wasHorizontal) return;

    this.suppressClick = true;
    this.dragging.set(false);
    const shouldOpen = this.offset() < -this.actionsWidth() / 2;
    if (shouldOpen) {
      this.coordinator.markSwiped();
      this.open();
    } else {
      this.close();
    }
    // Garante a posição final mesmo que o estado de abertura não mude.
    this.offset.set(shouldOpen ? -this.actionsWidth() : 0);
    setTimeout(() => this.suppressClick = false, 0);
  }

  onPointerCancel(): void {
    this.pointerId = null;
    this.direction = 'none';
    this.dragging.set(false);
    this.offset.set(this.isOpen() ? -this.actionsWidth() : 0);
  }

  open(): void {
    this.coordinator.openRowId.set(this.rowId);
  }

  close(): void {
    if (this.isOpen()) this.coordinator.openRowId.set(null);
  }

  trigger(action: SwipeAction): void {
    this.close();
    this.action.emit(action.id);
  }
}
