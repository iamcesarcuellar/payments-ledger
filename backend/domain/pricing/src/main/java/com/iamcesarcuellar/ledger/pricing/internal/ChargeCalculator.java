package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.pricing.ChargeConcept;
import com.iamcesarcuellar.ledger.pricing.Rates;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What a merchant's payment pays, in integers of the minor unit only (ADR 51). Each charge is rounded half up on its
 * own: the fee is its rate of the amount, rounded, plus its fixed part, kept within its minimum and maximum; its VAT is
 * the VAT rate of that rounded fee; each withholding is its rate of the amount. The net never goes below zero: when the
 * charges do not fit in the amount, the withholdings go first, and the fee shrinks to the largest one that fits,
 * together with its VAT, in what is left. If the withholdings alone do not fit (rounding can do that on an amount of a
 * few centavos), they are taken in a fixed order, the order the rules were created in, and each is cut to what is left.
 */
final class ChargeCalculator {

    /** A withholding rule as it is in force: its version and rate. */
    record Withholding(UUID ruleId, UUID versionId, int rate) {}

    /** A charge computed for the payment, before it is numbered and written. */
    record Computed(
            ChargeConcept concept, long base, int rate, long calculated, long amount, UUID versionId, UUID ruleId) {}

    /**
     * The charges in the order they are written (fee, VAT, withholdings), the net, and whether the fee or a
     * withholding had to be cut to fit.
     */
    record Result(List<Computed> charges, long net, boolean feeReduced, boolean withholdingsCut) {}

    private ChargeCalculator() {}

    /**
     * @param fee the tariff in force (enabled), or null when there is none
     * @param vat the VAT rate in force, or null when none was ever set (then no VAT is charged or written)
     * @param withholdings the rules that are on, oldest rule first
     */
    static Result compute(long amount, FeeTariff fee, VatRate vat, List<Withholding> withholdings) {
        long left = amount;
        boolean cut = false;
        List<Computed> taken = new ArrayList<>(withholdings.size());
        for (Withholding withholding : withholdings) {
            long calculated = Rates.of(amount, withholding.rate());
            long charged = Math.min(calculated, left);
            cut |= charged < calculated;
            left -= charged;
            taken.add(new Computed(
                    ChargeConcept.WITHHOLDING,
                    amount,
                    withholding.rate(),
                    calculated,
                    charged,
                    withholding.versionId(),
                    withholding.ruleId()));
        }

        List<Computed> charges = new ArrayList<>(taken.size() + 2);
        boolean reduced = false;
        if (fee != null) {
            long calculated = Math.addExact(Rates.of(amount, fee.rate()), fee.fixedAmount());
            if (fee.minimumAmount() != null) {
                calculated = Math.max(calculated, fee.minimumAmount());
            }
            if (fee.maximumAmount() != null) {
                calculated = Math.min(calculated, fee.maximumAmount());
            }
            int vatRate = vat == null ? 0 : vat.rate();
            long charged = calculated;
            if (Math.addExact(charged, Rates.of(charged, vatRate)) > left) {
                charged = largestFitting(Math.min(calculated, left), vatRate, left);
                reduced = true;
            }
            long vatAmount = Rates.of(charged, vatRate);
            left -= charged + vatAmount;
            charges.add(new Computed(ChargeConcept.FEE, amount, fee.rate(), calculated, charged, fee.id(), null));
            if (vat != null) {
                charges.add(new Computed(ChargeConcept.VAT, charged, vat.rate(), vatAmount, vatAmount, vat.id(), null));
            }
        }
        charges.addAll(taken);
        if (left < 0) {
            throw new IllegalStateException("Charges of " + amount + " left a negative net");
        }
        return new Result(List.copyOf(charges), left, reduced, cut);
    }

    /**
     * The largest fee of at most {@code ceiling} that, with its VAT, fits in {@code room}. A fee plus its VAT never
     * shrinks as the fee grows, so a binary search finds it; zero always fits.
     */
    private static long largestFitting(long ceiling, int vatRate, long room) {
        long low = 0;
        long high = ceiling;
        while (low < high) {
            long middle = low + (high - low + 1) / 2;
            if (middle + Rates.of(middle, vatRate) <= room) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }
}
