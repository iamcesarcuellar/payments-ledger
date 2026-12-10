package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.ChartAccount;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The organization's activity for the dashboard (ADR 117), from the movements projection, which is behind the ledger by
 * design: today, the last seven days and the last thirty (each counting today), in the time zone the product already uses
 * for its cutoffs; and a series by hour of the last 24 hours and by day of the last 30 days, starting no earlier than the
 * organization's first movement (no day is made up). By currency, never adding COP and USD. Each figure is how many
 * operations and how much: payments received (their gross amount), returns and refunds (what left through the rail),
 * payouts requested and paid, fees charged (how many and what they charged) and, apart, what returns undid of them, with
 * the result of the period: income minus expenses of the example chart, a management figure, not a tax one. It says how
 * far behind the projection is.
 */
@Service
public class ActivityQueries {

    /** How many operations and how much they add up to. */
    public record Figure(
            @Schema(description = "How many operations, each counted once; for `fees`, how many fee lines.")
            long count,

            @Schema(description = "What they add up to, in the minor unit of its currency.")
            long amount) {}

    /** What happened in one currency in one stretch of time. */
    public record Activity(
            @Schema(
                    description = "Incoming payments: how many, and their gross amount, what the simulated "
                            + "instant-payment rail brought in.")
            Figure paymentsReceived,

            @Schema(description = "Returns of incoming payments: how many, and what left through the rail for them.")
            Figure returns,

            @Schema(description = "Refunds of incoming payments: how many, and what left through the rail for them.")
            Figure refunds,

            @Schema(description = "Payouts requested: how many, and what they took out of their wallets.")
            Figure payoutsRequested,

            @Schema(description = "Payouts the simulated bank paid: how many, and how much.")
            Figure payoutsPaid,

            @Schema(description = "Fees charged: how many fee lines, and what they charged.")
            Figure fees,

            @Schema(
                    description = "What debits on the fee income account took back of the fees, such as the "
                            + "charges of a returned payment, in the minor unit of its currency.")
            long feesUndone,

            @Schema(
                    description =
                            "Credits minus debits on the income accounts, in the minor unit of its " + "currency.")
            long income,

            @Schema(
                    description =
                            "Debits minus credits on the expense accounts, in the minor unit of its " + "currency.")
            long expenses,

            @Schema(
                    description = "`income` minus `expenses`, in the minor unit of its currency: a management "
                            + "figure of the example chart, not a tax one.")
            long result) {}

    /** A stretch of time: its name, its bounds and its activity by currency. */
    public record Period(
            @Schema(
                    description = "Which period it is, each counting today in `timeZone`. `today`: since the "
                            + "start of today; `last_7_days`: since the start of the day 6 days ago; "
                            + "`last_30_days`: since the start of the day 29 days ago.",
                    allowableValues = {"today", "last_7_days", "last_30_days"})
            String name,

            @Schema(description = "The start of the period, included: the start of a day in `timeZone`.")
            Instant from,

            @Schema(description = "The end of the period: when the activity was read.")
            Instant to,

            @Schema(
                    description = "The activity of each currency that moved in the period, by currency code; "
                            + "empty when nothing moved.")
            Map<String, Activity> currencies) {}

    /** One bucket of a series: where it starts and its activity by currency (empty when nothing happened). */
    public record Bucket(
            @Schema(
                    description = "When the hour or the day starts: on the hour, or at the start of a day in "
                            + "`timeZone`.")
            Instant from,

            @Schema(
                    description = "The activity of each currency that moved in the hour or the day, by "
                            + "currency code; empty when nothing moved.")
            Map<String, Activity> currencies) {}

    /**
     * How far behind the projection is: the consumer's lag as the worker last measured it, the organization's ledger lines
     * the projection does not show yet, and until when it shows every line ({@code upToDate}).
     */
    public record Freshness(
            @Schema(
                    description = "How many events of the movements topic the projection's consumer has not "
                            + "committed yet, over all its partitions and for every organization, as last "
                            + "measured; 0 when it was never measured.")
            long consumerLag,

            @Schema(
                    description = "When the oldest of those measurements was taken; null when the lag was "
                            + "never measured.")
            Instant lagMeasuredAt,

            @Schema(description = "How many of the organization's ledger lines the projection does not show yet.")
            long missingLines,

            @Schema(
                    description = "Until when the projection shows every line of the organization: the instant "
                            + "of the oldest entry it lacks a line of, or when the activity was read if it "
                            + "lacks none.")
            Instant upToDate) {}

    public record OrganizationActivity(
            @Schema(description = "The organization's identifier.")
            UUID organizationId,

            @Schema(
                    description = "The time zone of the periods and the days, as an IANA name: America/Bogota "
                            + "unless configured otherwise.")
            String timeZone,

            @Schema(description = "When the activity was read: the end of every period.")
            Instant asOf,

            @Schema(description = "How far behind the ledger the movements projection is.")
            Freshness projection,

            @Schema(description = "The currencies the organization has posting accounts in, by currency code.")
            List<String> currencies,

            @Schema(description = "The three periods, in this order: `today`, `last_7_days` and `last_30_days`.")
            List<Period> periods,

            @Schema(
                    description = "The hours of the last 24, oldest first, from the hour of the organization's "
                            + "first movement when that is later; empty when it has none.")
            List<Bucket> hourly,

            @Schema(
                    description = "The days of the last 30 in `timeZone`, today included, oldest first, from "
                            + "the day of the organization's first movement when that is later; empty when it "
                            + "has none.")
            List<Bucket> daily) {}

    private record Row(
            UUID entryId,
            UUID accountId,
            String side,
            long amount,
            String currency,
            String kind,
            UUID originId,
            String holdOriginType,
            UUID holdOriginId,
            Instant recordedAt) {}

    /** Running figures of one currency in one bucket, with the operations counted once each. */
    private static final class Tally {
        final Map<String, Set<String>> operations = new HashMap<>();
        final Map<String, Long> amounts = new HashMap<>();
        long feesUndone;
        long income;
        long expenses;
        long feeLines;

        void add(String figure, String operation, long amount) {
            if (operation != null) {
                operations.computeIfAbsent(figure, name -> new HashSet<>()).add(operation);
            }
            amounts.merge(figure, amount, Math::addExact);
        }

        Figure figure(String name) {
            return new Figure(operations.getOrDefault(name, Set.of()).size(), amounts.getOrDefault(name, 0L));
        }

        Activity activity() {
            long fees = amounts.getOrDefault("fees", 0L);
            return new Activity(
                    figure("payments"),
                    figure("returns"),
                    figure("refunds"),
                    figure("payoutsRequested"),
                    figure("payoutsPaid"),
                    new Figure(feeLines, fees),
                    feesUndone,
                    income,
                    expenses,
                    income - expenses);
        }
    }

    private final JdbcClient jdbc;
    private final AccountDirectory accounts;
    private final ConsumerLagStore lags;
    private final Clock clock;
    private final ZoneId zone;

    public ActivityQueries(
            JdbcClient jdbc,
            AccountDirectory accounts,
            ConsumerLagStore lags,
            Clock clock,
            @Value("${ledger.payouts.cutoff-zone:America/Bogota}") String zone) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.lags = lags;
        this.clock = clock;
        this.zone = ZoneId.of(zone);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OrganizationActivity read(ActiveOrganization active) {
        active.require(Permission.DASHBOARD_VIEW);
        UUID organizationId = active.organizationId();
        Instant now = clock.instant();
        ZonedDateTime today = now.atZone(zone).truncatedTo(ChronoUnit.DAYS);
        Instant dayFrom = today.minusDays(29).toInstant();
        Instant hourFrom = now.truncatedTo(ChronoUnit.HOURS).minus(23, ChronoUnit.HOURS);
        Instant from = dayFrom.isBefore(hourFrom) ? dayFrom : hourFrom;

        Set<UUID> rail = new HashSet<>();
        Set<UUID> fees = new HashSet<>();
        Map<UUID, AccountType> types = new HashMap<>();
        List<String> currencies = jdbc.sql("""
                        SELECT DISTINCT currency FROM ledger.balances WHERE organization_id = :organizationId
                        ORDER BY currency""")
                .param("organizationId", organizationId)
                .query(String.class)
                .list();
        for (String currency : currencies) {
            for (ChartAccount account : accounts.chart(organizationId, currency)) {
                if (!account.isPosting()) {
                    continue;
                }
                types.put(account.id(), account.type());
                if (account.purpose() == AccountPurpose.RAIL_CLEARING) {
                    rail.add(account.id());
                } else if (account.purpose() == AccountPurpose.FEE_INCOME) {
                    fees.add(account.id());
                }
            }
        }

        Instant first = jdbc.sql(
                        "SELECT min(recorded_at) FROM ledger.movements WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query((rs, row) -> instant(rs.getObject(1, OffsetDateTime.class)))
                .optional()
                .orElse(null);

        Map<String, Tally> todayTally = new TreeMap<>();
        Map<String, Tally> weekTally = new TreeMap<>();
        Map<String, Tally> monthTally = new TreeMap<>();
        Instant weekFrom = today.minusDays(6).toInstant();
        Instant todayFrom = today.toInstant();
        TreeMap<Instant, Map<String, Tally>> hourly = new TreeMap<>();
        TreeMap<Instant, Map<String, Tally>> daily = new TreeMap<>();
        if (first != null) {
            Instant hourStart = first.isAfter(hourFrom) ? first.truncatedTo(ChronoUnit.HOURS) : hourFrom;
            for (Instant hour = hourStart; !hour.isAfter(now); hour = hour.plus(1, ChronoUnit.HOURS)) {
                hourly.put(hour, new TreeMap<>());
            }
            ZonedDateTime firstDay = first.atZone(zone).truncatedTo(ChronoUnit.DAYS);
            ZonedDateTime dayStart = firstDay.toInstant().isAfter(dayFrom) ? firstDay : today.minusDays(29);
            for (ZonedDateTime day = dayStart; !day.isAfter(today); day = day.plusDays(1)) {
                daily.put(day.toInstant(), new TreeMap<>());
            }
        }

        for (Row row : rows(organizationId, from)) {
            List<Map<String, Tally>> into = new ArrayList<>();
            if (!row.recordedAt().isBefore(dayFrom)) {
                into.add(monthTally);
                into.add(
                        daily.floorEntry(row.recordedAt()) == null
                                ? new HashMap<>()
                                : daily.floorEntry(row.recordedAt()).getValue());
            }
            if (!row.recordedAt().isBefore(weekFrom)) {
                into.add(weekTally);
            }
            if (!row.recordedAt().isBefore(todayFrom)) {
                into.add(todayTally);
            }
            if (!row.recordedAt().isBefore(hourFrom) && hourly.floorEntry(row.recordedAt()) != null) {
                into.add(hourly.floorEntry(row.recordedAt()).getValue());
            }
            for (Map<String, Tally> bucket : into) {
                count(bucket.computeIfAbsent(row.currency(), currency -> new Tally()), row, rail, fees, types);
            }
        }

        List<Period> periods = List.of(
                new Period("today", todayFrom, now, activities(todayTally)),
                new Period("last_7_days", weekFrom, now, activities(weekTally)),
                new Period("last_30_days", dayFrom, now, activities(monthTally)));
        List<Bucket> hours = new ArrayList<>();
        hourly.forEach((start, tallies) -> hours.add(new Bucket(start, activities(tallies))));
        List<Bucket> days = new ArrayList<>();
        daily.forEach((start, tallies) -> days.add(new Bucket(start, activities(tallies))));
        return new OrganizationActivity(
                organizationId, zone.getId(), now, freshness(organizationId, now), currencies, periods, hours, days);
    }

    /** Counts one movement: the operation it belongs to, and how much of it the figure takes. */
    private static void count(Tally tally, Row row, Set<UUID> rail, Set<UUID> fees, Map<UUID, AccountType> types) {
        boolean debit = "debit".equals(row.side());
        boolean railCredit = !debit && rail.contains(row.accountId());
        switch (row.kind()) {
            // The gross amount is what the rail brought: its debit. The wallet's debits for the charges are not
            // received.
            case "incoming_payment" ->
                tally.add(
                        "payments",
                        row.entryId().toString(),
                        debit && rail.contains(row.accountId()) ? row.amount() : 0);
            case "payment_return" -> tally.add("returns", row.originId().toString(), railCredit ? row.amount() : 0);
            case "hold_capture" -> {
                if ("payment_return".equals(row.holdOriginType())) {
                    tally.add("returns", row.holdOriginId().toString(), railCredit ? row.amount() : 0);
                } else if ("payment_refund".equals(row.holdOriginType())) {
                    tally.add("refunds", row.holdOriginId().toString(), railCredit ? row.amount() : 0);
                }
            }
            case "payout_request" -> tally.add("payoutsRequested", row.entryId().toString(), debit ? row.amount() : 0);
            case "payout_settlement" -> tally.add("payoutsPaid", row.entryId().toString(), debit ? row.amount() : 0);
            default -> {}
        }
        if (fees.contains(row.accountId())) {
            if (debit) {
                tally.feesUndone = Math.addExact(tally.feesUndone, row.amount());
            } else {
                tally.feeLines++;
                tally.add("fees", null, row.amount());
            }
        }
        AccountType type = types.get(row.accountId());
        if (type == AccountType.INCOME) {
            tally.income = Math.addExact(tally.income, debit ? -row.amount() : row.amount());
        } else if (type == AccountType.EXPENSE) {
            tally.expenses = Math.addExact(tally.expenses, debit ? row.amount() : -row.amount());
        }
    }

    private static Map<String, Activity> activities(Map<String, Tally> tallies) {
        Map<String, Activity> activities = new LinkedHashMap<>();
        tallies.forEach((currency, tally) -> activities.put(currency, tally.activity()));
        return activities;
    }

    private List<Row> rows(UUID organizationId, Instant from) {
        return jdbc.sql("""
                        SELECT m.entry_id, m.account_id, m.side, m.amount, m.currency, m.entry_kind, m.origin_id,
                               h.origin_type AS hold_origin_type, h.origin_id AS hold_origin_id, m.recorded_at
                        FROM ledger.movements m
                        LEFT JOIN ledger.holds h ON m.entry_kind = 'hold_capture' AND h.id = m.origin_id
                        WHERE m.organization_id = :organizationId AND m.recorded_at >= :from
                        ORDER BY m.entry_id, m.line_no""")
                .param("organizationId", organizationId)
                .param("from", OffsetDateTime.ofInstant(from, java.time.ZoneOffset.UTC))
                .query((rs, row) -> new Row(
                        rs.getObject("entry_id", UUID.class),
                        rs.getObject("account_id", UUID.class),
                        rs.getString("side"),
                        rs.getLong("amount"),
                        rs.getString("currency"),
                        rs.getString("entry_kind"),
                        rs.getObject("origin_id", UUID.class),
                        rs.getString("hold_origin_type"),
                        rs.getObject("hold_origin_id", UUID.class),
                        instant(rs.getObject("recorded_at", OffsetDateTime.class))))
                .list();
    }

    private Freshness freshness(UUID organizationId, Instant now) {
        long lag = 0;
        Instant measuredAt = null;
        for (PartitionLag partition : lags.all()) {
            if (MovementProjection.CONSUMER.equals(partition.consumer())
                    && EventCatalog.MOVEMENTS.name().equals(partition.topic())) {
                lag += partition.lag();
                if (measuredAt == null || partition.measuredAt().isBefore(measuredAt)) {
                    measuredAt = partition.measuredAt();
                }
            }
        }
        Object[] missing = jdbc.sql("""
                        SELECT count(*) AS lines, min(uuid_extract_timestamp(l.entry_id)) AS oldest
                        FROM ledger.entry_lines l
                        WHERE l.organization_id = :organizationId
                            AND NOT EXISTS (SELECT 1 FROM ledger.movements m WHERE m.entry_id = l.entry_id AND m.line_no = l.line_no)""")
                .param("organizationId", organizationId)
                .query((rs, row) ->
                        new Object[] {rs.getLong("lines"), instant(rs.getObject("oldest", OffsetDateTime.class))})
                .single();
        long lines = (Long) missing[0];
        Instant oldest = (Instant) missing[1];
        return new Freshness(lag, measuredAt, lines, lines == 0 ? now : oldest);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
