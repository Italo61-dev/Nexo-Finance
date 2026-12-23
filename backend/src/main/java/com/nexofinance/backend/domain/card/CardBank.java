package com.nexofinance.backend.domain.card;

/** Card issuers offered in the card registration flow; OTHER takes a free bank name. */
public enum CardBank {
    NUBANK("Nubank"),
    INTER("Inter"),
    ITAU("Itaú"),
    BRADESCO("Bradesco"),
    SANTANDER("Santander"),
    BANCO_DO_BRASIL("Banco do Brasil"),
    CAIXA("Caixa"),
    C6("C6 Bank"),
    XP("XP"),
    BTG("BTG Pactual"),
    MERCADO_PAGO("Mercado Pago"),
    PICPAY("PicPay"),
    OTHER(null);

    private final String displayName;

    CardBank(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
