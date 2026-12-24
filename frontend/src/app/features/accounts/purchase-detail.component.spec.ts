import { TestBed } from '@angular/core/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { CreditCard, InvoicePurchase } from '../../core/models/credit-card.models';
import { SwipeAction } from '../../shared/components/swipe-row/swipe-row.component';
import { PurchaseDetailComponent } from './purchase-detail.component';

describe('PurchaseDetailComponent', () => {
  const card = { accountId: 7, name: 'Roxinho', lastFourDigits: '1234' } as unknown as CreditCard;
  const EDIT: SwipeAction = { id: 'edit', label: 'Editar', icon: 'edit', tone: 'primary' };
  const REFUND: SwipeAction = { id: 'refund', label: 'Estornar', icon: 'undo', tone: 'warning' };
  const REMOVE: SwipeAction = { id: 'delete-refund', label: 'Excluir', icon: 'delete', tone: 'danger' };

  function setup(purchase: object, actions: SwipeAction[], hideValues = false) {
    TestBed.configureTestingModule({ imports: [PurchaseDetailComponent], providers: [provideNoopAnimations()] });
    const fixture = TestBed.createComponent(PurchaseDetailComponent);
    fixture.componentRef.setInput('purchase', purchase as InvoicePurchase);
    fixture.componentRef.setInput('card', card);
    fixture.componentRef.setInput('actions', actions);
    fixture.componentRef.setInput('hideValues', hideValues);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const chosen: string[] = [];
    fixture.componentInstance.choose.subscribe(id => chosen.push(id));
    return { el, chosen, text: () => el.textContent!.replace(/\s+/g, ' ') };
  }

  it('mostra valor, parcela, total da compra, categoria e o que já foi estornado', () => {
    const { text } = setup({
      id: 9, description: 'Notebook', amount: 1000, referenceDate: '2026-12-24', categoryName: 'Casa', subcategoryName: 'Eletrônicos',
      installmentNumber: 1, installmentCount: 3, installmentTotalAmount: 3000, installmentPurchaseDate: '2026-12-24', refundedAmount: 200
    }, [EDIT, REFUND]);
    expect(text()).toContain('Notebook');
    expect(text()).toContain('Roxinho •••• 1234');
    expect(text()).toContain('R$ 1.000,00');
    expect(text()).toContain('Parcela 1 de 3');
    expect(text()).toContain('R$ 3.000,00 em 3x');
    expect(text()).toContain('Casa › Eletrônicos');
    expect(text()).toContain('Já estornado');
    expect(text()).toContain('Estorno parcial');
  });

  it('avisa a ação escolhida', () => {
    const { el, chosen } = setup({ id: 9, description: 'Mercado', amount: 120, referenceDate: '2026-12-24' }, [EDIT, REFUND]);
    const buttons = Array.from(el.querySelectorAll<HTMLButtonElement>('.action'));
    expect(buttons.map(b => b.textContent!.trim())).toEqual(['editEditar', 'undoEstornar']);
    buttons[1].click();
    expect(chosen).toEqual(['refund']);
  });

  it('estorno mostra + e "Excluir estorno"; o olho fechado esconde os valores', () => {
    const { text } = setup({ id: 12, description: 'Devolução', amount: 30, referenceDate: '2026-12-24', refund: true }, [EDIT, REMOVE], true);
    expect(text()).toContain('+ R$ ••••');
    expect(text()).toContain('Excluir estorno');
    expect(text()).not.toContain('À vista');
  });
});
