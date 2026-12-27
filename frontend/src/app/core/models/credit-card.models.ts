export type CardBank =
  | 'NUBANK' | 'INTER' | 'ITAU' | 'BRADESCO' | 'SANTANDER' | 'BANCO_DO_BRASIL'
  | 'CAIXA' | 'C6' | 'XP' | 'BTG' | 'MERCADO_PAGO' | 'PICPAY' | 'OTHER';

export type CardColor = 'GREEN' | 'GRAPHITE' | 'BLUE' | 'WINE' | 'GOLD' | 'ROSE';

/** Espelha BillingCycleDTO da API. Datas em ISO (AAAA-MM-DD). */
export interface BillingCycle {
  purchasesFrom: string;
  purchasesUntil: string;
  closingDate: string;
  dueDate: string;
  /** AAAA-MM */
  planningMonth: string;
}

/** Faturas de um cartão já salvo com um vencimento ainda não salvo (#184). */
export interface CardSettingsPreview {
  /** A fatura aberta tem movimento e continua com as datas atuais; o novo dia vale a partir da seguinte. */
  currentKept: boolean;
  cycles: BillingCycle[];
}

export type InvoiceStatus = 'OPEN' | 'CLOSED' | 'PAID';

/** Espelha InvoiceResponseDTO da API. `id` vem nulo nas próximas faturas, que ainda são previsão. */
export interface Invoice {
  id: number | null;
  /** AAAA-MM do vencimento */
  dueMonth: string;
  purchasesFrom: string;
  purchasesUntil: string;
  closingDate: string;
  dueDate: string;
  planningMonth: string;
  totalAmount: number;
  paidAmount: number;
  remainingAmount: number;
  purchaseCount: number;
  status: InvoiceStatus;
  /** Aberta hoje. */
  current: boolean;
  /** Ainda não começou (datas são previsão). */
  upcoming: boolean;
  /** Fechada, sem quitar e já passou do vencimento. */
  overdue: boolean;
  /** Crédito de faturas anteriores usado nesta (#188): pagamento a mais que passou adiante. */
  previousCredit?: number;
  /** Quanto sobrou desta fatura como crédito para a seguinte (#188). */
  creditLeft?: number;
}

export interface InvoicePayment {
  id: number;
  amount: number;
  paymentDate: string;
  /** Conta que pagou (#126); nula nos pagamentos antigos. */
  sourceAccountId?: number | null;
  sourceAccountName?: string | null;
}

export interface InvoicePurchase {
  id: number;
  description: string;
  amount: number;
  referenceDate: string;
  categoryName?: string | null;
  subcategoryName?: string | null;
  /** Compra que este item estorna (#106). */
  refundOfId?: number | null;
  refundedAmount?: number;
  /** Estorno, ligado a uma compra ou avulso (#116). */
  refund?: boolean;
  /** Compra parcelada (#112). */
  installmentNumber?: number | null;
  installmentCount?: number | null;
  /** Planejado cujo mês acabou sem confirmação ("Não feito", #187). */
  planReleased?: boolean;
}

export interface InvoiceDetail {
  invoice: Invoice;
  purchases: InvoicePurchase[];
  payments: InvoicePayment[];
  /** Gastos planejados com data nesta fatura (#187): à parte, fora do total a pagar. */
  planned?: InvoicePurchase[];
}

export interface InvoicePaymentRequest {
  amount: number;
  paymentDate: string;
  /** Conta de onde saiu o dinheiro (#126). */
  sourceAccountId?: number | null;
}

export function invoiceStatusLabel(invoice: Invoice): string {
  if (invoice.upcoming) return 'Próxima';
  if (invoice.status === 'OPEN') return 'Aberta';
  if (invoice.status === 'PAID') return 'Paga';
  return invoice.overdue ? 'Vencida' : 'Fechada';
}

/** Espelha CreditCardResponseDTO da API. O id do cartão é o id da conta. */
export interface CreditCard {
  accountId: number;
  name: string;
  bank: CardBank;
  bankName: string;
  color: CardColor | null;
  lastFourDigits: string;
  creditLimit: number;
  dueDay: number;
  closingDaysBeforeDue: number;
  active: boolean;
  openCycle: BillingCycle;
  /** Fatura a pagar: a fechada mais antiga sem quitar, ou a aberta. */
  nextInvoice?: Invoice | null;
  createdAt: string;
  updatedAt: string;
  /** Limite usado e disponível (#126). Disponível fica negativo se passou do limite. */
  usedLimit?: number;
  availableLimit?: number;
}

/** Espelha CreditCardRequestDTO da API. */
export interface CreditCardRequest {
  name: string;
  bank: CardBank;
  otherBankName: string | null;
  color: CardColor | null;
  lastFourDigits: string;
  creditLimit: number;
  dueDay: number;
  closingDaysBeforeDue: number;
}

export interface CardTheme {
  /** Fundo do cartão desenhado. */
  background: string;
  /** Cor do texto sobre o cartão. */
  ink: string;
}

export interface CardBankOption extends CardTheme {
  value: Exclude<CardBank, 'OTHER'>;
  name: string;
  logo: string;
}

export interface CardColorOption extends CardTheme {
  value: CardColor;
  label: string;
}

/** Visual de cada banco (cores do cartão e logo em /public/banks). */
export const CARD_BANKS: readonly CardBankOption[] = [
  { value: 'NUBANK', name: 'Nubank', logo: 'banks/nubank.png', background: 'linear-gradient(135deg, #9A2BE2 0%, #820AD1 45%, #4B0B85 100%)', ink: '#FFFFFF' },
  { value: 'INTER', name: 'Inter', logo: 'banks/inter.png', background: 'linear-gradient(135deg, #FF8A1F 0%, #FF7A00 45%, #C24E00 100%)', ink: '#FFFFFF' },
  { value: 'ITAU', name: 'Itaú', logo: 'banks/itau.png', background: 'linear-gradient(135deg, #1E4FB8 0%, #003399 50%, #001A4D 100%)', ink: '#FFFFFF' },
  { value: 'BRADESCO', name: 'Bradesco', logo: 'banks/bradesco.png', background: 'linear-gradient(135deg, #E8174A 0%, #CC092F 50%, #7A0019 100%)', ink: '#FFFFFF' },
  { value: 'SANTANDER', name: 'Santander', logo: 'banks/santander.png', background: 'linear-gradient(135deg, #FF2A2A 0%, #EC0000 50%, #9E0000 100%)', ink: '#FFFFFF' },
  { value: 'BANCO_DO_BRASIL', name: 'Banco do Brasil', logo: 'banks/bb.png', background: 'linear-gradient(135deg, #FFF45C 0%, #FCE62E 50%, #E8B800 100%)', ink: '#1B2A6B' },
  { value: 'CAIXA', name: 'Caixa', logo: 'banks/caixa.png', background: 'linear-gradient(135deg, #1C7FD1 0%, #005CA9 50%, #0A3566 100%)', ink: '#FFFFFF' },
  { value: 'C6', name: 'C6 Bank', logo: 'banks/c6.png', background: 'linear-gradient(135deg, #3A3A3A 0%, #1F1F1F 50%, #0A0A0A 100%)', ink: '#FFFFFF' },
  { value: 'XP', name: 'XP', logo: 'banks/xp.png', background: 'linear-gradient(135deg, #2A2A2A 0%, #111111 55%, #000000 100%)', ink: '#F5D77A' },
  { value: 'BTG', name: 'BTG Pactual', logo: 'banks/btg.png', background: 'linear-gradient(135deg, #2D6FD1 0%, #195AB4 50%, #0B2E66 100%)', ink: '#FFFFFF' },
  { value: 'MERCADO_PAGO', name: 'Mercado Pago', logo: 'banks/mercadopago.svg', background: 'linear-gradient(135deg, #2CC6F5 0%, #00A6E0 50%, #00689E 100%)', ink: '#FFFFFF' },
  { value: 'PICPAY', name: 'PicPay', logo: 'banks/picpay.svg', background: 'linear-gradient(135deg, #3BD877 0%, #21C25E 50%, #0E8A40 100%)', ink: '#FFFFFF' }
];

/** Cores para "Outro banco". */
export const CARD_COLORS: readonly CardColorOption[] = [
  { value: 'GREEN', label: 'Verde', background: 'linear-gradient(135deg, #1BF089 0%, #00A859 50%, #006B3C 100%)', ink: '#FFFFFF' },
  { value: 'GRAPHITE', label: 'Grafite', background: 'linear-gradient(135deg, #4A5550 0%, #2A322E 50%, #131A17 100%)', ink: '#FFFFFF' },
  { value: 'BLUE', label: 'Azul', background: 'linear-gradient(135deg, #5B9BFF 0%, #2F6FE0 50%, #173E8C 100%)', ink: '#FFFFFF' },
  { value: 'WINE', label: 'Vinho', background: 'linear-gradient(135deg, #B23A5B 0%, #7D1F3A 50%, #4A0F22 100%)', ink: '#FFFFFF' },
  { value: 'GOLD', label: 'Dourado', background: 'linear-gradient(135deg, #F7E08A 0%, #D9B44A 50%, #9C7A22 100%)', ink: '#2A2108' },
  { value: 'ROSE', label: 'Rosé', background: 'linear-gradient(135deg, #FFC2D1 0%, #F08FAA 50%, #B85A78 100%)', ink: '#3A1220' }
];

export const NEUTRAL_CARD_THEME: CardTheme = {
  background: 'linear-gradient(135deg, #2A3631 0%, #1A2420 55%, #101614 100%)',
  ink: '#F2F7F4'
};

export function cardBankOption(bank: CardBank | null | undefined): CardBankOption | undefined {
  return CARD_BANKS.find(option => option.value === bank);
}

/** Visual do cartão salvo: cor do banco, ou a cor escolhida para "Outro banco". */
export function cardTheme(bank: CardBank | null | undefined, color: CardColor | null | undefined): CardTheme {
  if (bank === 'OTHER') {
    return CARD_COLORS.find(option => option.value === color) ?? CARD_COLORS[0];
  }
  return cardBankOption(bank) ?? NEUTRAL_CARD_THEME;
}
