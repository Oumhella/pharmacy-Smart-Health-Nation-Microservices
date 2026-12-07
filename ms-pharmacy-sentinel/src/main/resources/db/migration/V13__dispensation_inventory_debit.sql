CREATE TABLE pharmacy_inventory_debit (
    dispensation_id UUID PRIMARY KEY,
    pharmacy_code VARCHAR(64) NOT NULL REFERENCES pharmacy_office(code),
    request_lines TEXT NOT NULL
);

ALTER TABLE pharmacy_inventory_movement
    DROP CONSTRAINT pharmacy_inventory_movement_kind_check,
    ADD CONSTRAINT pharmacy_inventory_movement_kind_check
        CHECK (kind IN ('INITIAL', 'RESTOCK', 'CORRECTION', 'DISPENSATION')),
    ADD COLUMN dispensation_id UUID REFERENCES pharmacy_inventory_debit(dispensation_id),
    ADD CONSTRAINT pharmacy_inventory_movement_debit_check
        CHECK ((kind = 'DISPENSATION') = (dispensation_id IS NOT NULL));

CREATE UNIQUE INDEX pharmacy_inventory_one_debit_per_line
    ON pharmacy_inventory_movement (dispensation_id, medication_id)
    WHERE dispensation_id IS NOT NULL;

CREATE INDEX pharmacy_inventory_available_medication
    ON pharmacy_inventory (medication_id, pharmacy_code)
    WHERE quantity > 0;
