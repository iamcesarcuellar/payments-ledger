-- The product calls what it makes for a merchant's year a withholding summary, not a certificate (ADR 56): issuing
-- certificates is each organization's obligation. The index that serves the summary's search keeps its definition and
-- takes the product's word.
ALTER INDEX pricing.payment_charges_certificate_idx RENAME TO payment_charges_summary_idx;
