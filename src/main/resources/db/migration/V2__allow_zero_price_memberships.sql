-- Permite membresías becadas / cortesía con precio acordado igual a 0.
-- Los pagos (payments.amount) mantienen estrictamente CHECK (amount > 0).

ALTER TABLE memberships
    DROP CHECK chk_memberships_price,
    ADD CONSTRAINT chk_memberships_price CHECK (price >= 0);
