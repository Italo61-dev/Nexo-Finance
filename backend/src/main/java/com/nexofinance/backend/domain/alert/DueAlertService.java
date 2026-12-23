package com.nexofinance.backend.domain.alert;

import com.nexofinance.backend.domain.alert.dto.DueAlertDTO;
import com.nexofinance.backend.domain.alert.dto.DueAlertReadRequestDTO;
import com.nexofinance.backend.domain.card.CreditCard;
import com.nexofinance.backend.domain.card.CreditCardRepository;
import com.nexofinance.backend.domain.card.InvoiceService;
import com.nexofinance.backend.domain.card.InvoiceStatus;
import com.nexofinance.backend.domain.card.dto.InvoiceResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Avisos de vencimento (#129): faturas e contas a pagar que vencem em até 3 dias ou já venceram.
 * Nada é gravado sobre o aviso em si: ele aparece enquanto houver o que pagar e some sozinho quando é pago.
 * Só o "lido" fica guardado, por etapa: quem leu "vence em 2 dias" é avisado de novo quando vencer.
 */
@Service
@RequiredArgsConstructor
public class DueAlertService {

    public static final int DAYS_AHEAD = 3;
    public static final String INVOICE = "INVOICE";
    public static final String BILL = "BILL";

    private final NamedParameterJdbcTemplate jdbc;
    private final CreditCardRepository creditCardRepository;
    private final InvoiceService invoiceService;

    @Transactional
    public List<DueAlertDTO> list(Long userId) {
        LocalDate today = invoiceService.billingToday();
        LocalDate limit = today.plusDays(DAYS_AHEAD);
        Set<String> read = readKeys(userId);
        List<DueAlertDTO> alerts = new ArrayList<>();

        for (CreditCard card : creditCardRepository.findByUserId(userId, false)) {
            Long accountId = card.getAccount().getId();
            for (InvoiceResponseDTO invoice : invoiceService.listInvoices(accountId, userId)) {
                if (invoice.id() == null || invoice.upcoming() || invoice.status() == InvoiceStatus.PAID) continue;
                if (invoice.remainingAmount().compareTo(BigDecimal.ZERO) <= 0 || invoice.dueDate().isAfter(limit)) continue;
                alerts.add(alert(INVOICE, invoice.id(), "Fatura " + card.getAccount().getName(), invoice.remainingAmount(),
                        invoice.dueDate(), today, read, accountId, invoice.dueMonth(), invoice.planningMonth()));
            }
        }

        MapSqlParameterSource params = new MapSqlParameterSource().addValue("userId", userId).addValue("limit", limit);
        jdbc.query("""
                SELECT t.id, t.description, t.amount, t.reference_date, t.planning_month
                FROM transactions t
                LEFT JOIN financial_accounts a ON a.id = t.financial_account_id
                WHERE t.user_id = :userId AND t.type = 'EXPENSE' AND t.transaction_status = 'PENDING'
                  AND NOT t.is_refund AND t.reference_date <= :limit
                  AND (a.id IS NULL OR a.account_type <> 'CREDIT_CARD')
                """, params, rs -> {
            alerts.add(alert(BILL, rs.getLong("id"), rs.getString("description"), rs.getBigDecimal("amount"),
                    rs.getDate("reference_date").toLocalDate(), today, read, null, null, rs.getString("planning_month")));
        });

        alerts.sort(Comparator.comparing(DueAlertDTO::dueDate).thenComparing(DueAlertDTO::kind).thenComparing(DueAlertDTO::referenceId));
        return alerts;
    }

    /** Marca como lidos só os avisos que existem agora para este usuário, na etapa em que estão. */
    @Transactional
    public void markRead(Long userId, DueAlertReadRequestDTO request) {
        List<DueAlertDTO> current = list(userId);
        for (DueAlertReadRequestDTO.Item item : request.items()) {
            current.stream()
                    .filter(a -> a.kind().equals(item.kind()) && a.referenceId().equals(item.referenceId()) && a.dueDate().equals(item.dueDate()))
                    .findFirst()
                    .ifPresent(a -> jdbc.update("""
                            INSERT INTO due_alert_reads (user_id, kind, reference_id, due_date, stage)
                            VALUES (:userId, :kind, :ref, :due, :stage)
                            ON CONFLICT ON CONSTRAINT uk_due_alert_read DO NOTHING
                            """, new MapSqlParameterSource()
                            .addValue("userId", userId).addValue("kind", a.kind()).addValue("ref", a.referenceId())
                            .addValue("due", a.dueDate()).addValue("stage", a.stage())));
        }
    }

    private Set<String> readKeys(Long userId) {
        Set<String> keys = new HashSet<>();
        jdbc.query("SELECT kind, reference_id, due_date, stage FROM due_alert_reads WHERE user_id = :userId",
                new MapSqlParameterSource("userId", userId),
                rs -> {
                    keys.add(key(rs.getString("kind"), rs.getLong("reference_id"), rs.getDate("due_date").toLocalDate(), rs.getString("stage")));
                });
        return keys;
    }

    private static DueAlertDTO alert(String kind, Long id, String title, BigDecimal amount, LocalDate due, LocalDate today,
                                     Set<String> read, Long accountId, String dueMonth, String planningMonth) {
        long days = ChronoUnit.DAYS.between(today, due);
        String stage = days < 0 ? "OVERDUE" : "SOON";
        return new DueAlertDTO(kind, id, title, amount.setScale(2, RoundingMode.HALF_UP), due, days, stage,
                read.contains(key(kind, id, due, stage)), accountId, dueMonth, planningMonth);
    }

    private static String key(String kind, Long id, LocalDate due, String stage) {
        return kind + ":" + id + ":" + due + ":" + stage;
    }
}
