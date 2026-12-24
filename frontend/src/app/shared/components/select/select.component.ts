import { Component, ElementRef, computed, input, output, signal, viewChild, viewChildren } from '@angular/core';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition } from '@angular/cdk/overlay';
import { MatIconModule } from '@angular/material/icon';

export interface SelectOption<T = string | number | null> {
  value: T;
  label: string;
  /** Texto pequeno ao lado (ex.: banco da conta). */
  hint?: string | null;
  /** Ícone do Material. */
  icon?: string;
  disabled?: boolean;
}

let nextId = 0;

/**
 * Lista de escolha padrão do app: botão com o valor atual e um painel com as opções.
 * Teclado: setas, Home/End, Enter/Espaço escolhem, Esc fecha, letras pulam para a opção.
 */
@Component({
  selector: 'nexo-select',
  standalone: true,
  imports: [CdkConnectedOverlay, CdkOverlayOrigin, MatIconModule],
  template: `
    <button
      #trigger
      type="button"
      class="trigger"
      cdkOverlayOrigin
      #origin="cdkOverlayOrigin"
      [id]="inputId()"
      [class.open]="open()"
      [class.invalid]="invalid()"
      [class.placeholder]="!selected()"
      [disabled]="disabled()"
      aria-haspopup="listbox"
      [attr.aria-expanded]="open()"
      [attr.aria-controls]="listId"
      [attr.aria-invalid]="invalid() || null"
      [attr.aria-labelledby]="ariaLabelledBy()"
      (click)="toggle()"
      (keydown)="onTriggerKey($event)"
    >
      @if (selected()?.icon; as icon) {
        <span class="lead" aria-hidden="true"><mat-icon>{{ icon }}</mat-icon></span>
      }
      <span class="value">
        {{ selected()?.label ?? placeholder() }}
        @if (selected()?.hint; as hint) { <span class="hint">{{ hint }}</span> }
      </span>
      <mat-icon class="chevron" aria-hidden="true">expand_more</mat-icon>
    </button>

    <ng-template
      cdkConnectedOverlay
      [cdkConnectedOverlayOrigin]="origin"
      [cdkConnectedOverlayOpen]="open()"
      [cdkConnectedOverlayPositions]="positions"
      [cdkConnectedOverlayWidth]="width() + 'px'"
      [cdkConnectedOverlayMinWidth]="width() + 'px'"
      [cdkConnectedOverlayHasBackdrop]="true"
      cdkConnectedOverlayBackdropClass="cdk-overlay-transparent-backdrop"
      [cdkConnectedOverlayFlexibleDimensions]="false"
      [cdkConnectedOverlayPush]="true"
      [cdkConnectedOverlayViewportMargin]="12"
      (backdropClick)="close()"
      (detach)="close(false)"
      (overlayKeydown)="onPanelKey($event)"
    >
      <ul class="nexo-select-panel" role="listbox" [id]="listId" [attr.aria-activedescendant]="activeId()" tabindex="-1" #panel>
        @for (option of options(); track $index) {
          <li
            #item
            role="option"
            class="nexo-select-option"
            [id]="listId + '-' + $index"
            [class.active]="$index === activeIndex()"
            [class.selected]="option.value === value()"
            [class.disabled]="option.disabled"
            [attr.aria-selected]="option.value === value()"
            [attr.aria-disabled]="option.disabled || null"
            (mouseenter)="activeIndex.set($index)"
            (click)="choose(option)"
          >
            @if (option.icon) {
              <span class="opt-icon" aria-hidden="true"><mat-icon>{{ option.icon }}</mat-icon></span>
            }
            <span class="opt-text">
              <span class="opt-label">{{ option.label }}</span>
              @if (option.hint) { <span class="opt-hint">{{ option.hint }}</span> }
            </span>
            @if (option.value === value()) {
              <mat-icon class="check" aria-hidden="true">check</mat-icon>
            }
          </li>
        }
      </ul>
    </ng-template>
  `,
  styles: [`
    :host { display: block; }
    .trigger {
      display: flex; align-items: center; gap: 0.6rem; width: 100%; min-height: 48px;
      padding: 0.45rem 0.75rem 0.45rem 0.9rem; border-radius: var(--nexo-radius-md);
      border: 1px solid var(--nexo-border); background: var(--nexo-surface-secondary);
      color: var(--nexo-text-primary); font: inherit; font-size: 0.95rem; text-align: left; cursor: pointer;
      transition: border-color .15s, box-shadow .15s, background .15s;
    }
    .trigger:hover:not(:disabled) { border-color: var(--nexo-text-muted); }
    .trigger:focus-visible, .trigger.open { outline: none; border-color: var(--nexo-primary); box-shadow: 0 0 0 3px var(--nexo-primary-glow); }
    .trigger.invalid { border-color: var(--nexo-danger); }
    .trigger:disabled { opacity: .55; cursor: not-allowed; }
    .trigger.placeholder .value { color: var(--nexo-text-muted); }
    .lead {
      display: inline-flex; align-items: center; justify-content: center; width: 30px; height: 30px; flex-shrink: 0;
      border-radius: 9px; background: var(--nexo-primary-glow); color: var(--nexo-primary-text);
    }
    .lead mat-icon { font-size: 18px; width: 18px; height: 18px; }
    .value { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .hint { margin-left: 0.35rem; font-size: 0.82rem; color: var(--nexo-text-muted); }
    .chevron { color: var(--nexo-text-muted); transition: transform .2s ease; flex-shrink: 0; }
    .open .chevron { transform: rotate(180deg); color: var(--nexo-primary-text); }
  `]
})
export class SelectComponent<T = string | number | null> {
  readonly options = input.required<SelectOption<T>[]>();
  readonly value = input<T | null>(null);
  readonly placeholder = input('Escolha uma opção');
  readonly invalid = input(false);
  readonly disabled = input(false);
  readonly inputId = input<string | null>(null);
  readonly ariaLabelledBy = input<string | null>(null);
  readonly valueChange = output<T>();

  readonly open = signal(false);
  readonly activeIndex = signal(-1);
  readonly width = signal(0);
  readonly listId = `nexo-select-${nextId++}`;

  private readonly trigger = viewChild.required<ElementRef<HTMLButtonElement>>('trigger');
  private readonly items = viewChildren<ElementRef<HTMLElement>>('item');
  private typed = '';
  private typedTimer?: ReturnType<typeof setTimeout>;

  readonly selected = computed(() => this.options().find(option => option.value === this.value()));
  readonly activeId = computed(() => (this.activeIndex() >= 0 ? `${this.listId}-${this.activeIndex()}` : null));

  readonly positions: ConnectedPosition[] = [
    { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 6 },
    { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -6 }
  ];

  toggle(): void {
    if (this.open()) this.close();
    else this.openPanel();
  }

  openPanel(): void {
    if (this.disabled()) return;
    this.width.set(this.trigger().nativeElement.getBoundingClientRect().width);
    const current = this.options().findIndex(option => option.value === this.value());
    this.activeIndex.set(current >= 0 ? current : this.nextEnabled(-1, 1));
    this.open.set(true);
    setTimeout(() => this.scrollActive());
  }

  close(refocus = true): void {
    if (!this.open()) return;
    this.open.set(false);
    if (refocus) this.trigger().nativeElement.focus();
  }

  choose(option: SelectOption<T>): void {
    if (option.disabled) return;
    if (option.value !== this.value()) this.valueChange.emit(option.value);
    this.close();
  }

  onTriggerKey(event: KeyboardEvent): void {
    if (this.open()) return this.onPanelKey(event);
    if (['ArrowDown', 'ArrowUp', 'Enter', ' '].includes(event.key)) {
      event.preventDefault();
      this.openPanel();
    }
  }

  onPanelKey(event: KeyboardEvent): void {
    const options = this.options();
    switch (event.key) {
      case 'ArrowDown': return this.move(event, this.nextEnabled(this.activeIndex(), 1));
      case 'ArrowUp': return this.move(event, this.nextEnabled(this.activeIndex(), -1));
      case 'Home': return this.move(event, this.nextEnabled(-1, 1));
      case 'End': return this.move(event, this.nextEnabled(options.length, -1));
      case 'Escape': event.preventDefault(); return this.close();
      case 'Tab': return this.close(false);
      case 'Enter':
      case ' ': {
        event.preventDefault();
        const option = options[this.activeIndex()];
        if (option) this.choose(option);
        return;
      }
    }
    if (event.key.length === 1 && /\S/.test(event.key)) this.typeAhead(event.key);
  }

  private move(event: KeyboardEvent, index: number): void {
    event.preventDefault();
    if (index < 0) return;
    this.activeIndex.set(index);
    this.scrollActive();
  }

  private nextEnabled(from: number, step: 1 | -1): number {
    const options = this.options();
    for (let i = from + step; i >= 0 && i < options.length; i += step) {
      if (!options[i].disabled) return i;
    }
    return from >= 0 && from < options.length ? from : -1;
  }

  private typeAhead(key: string): void {
    clearTimeout(this.typedTimer);
    this.typed += key.toLocaleLowerCase('pt-BR');
    this.typedTimer = setTimeout(() => (this.typed = ''), 600);
    const plain = (text: string) => text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase('pt-BR');
    const index = this.options().findIndex(option => !option.disabled && plain(option.label).startsWith(plain(this.typed)));
    if (index >= 0) {
      this.activeIndex.set(index);
      this.scrollActive();
    }
  }

  private scrollActive(): void {
    this.items()[this.activeIndex()]?.nativeElement.scrollIntoView({ block: 'nearest' });
  }
}
