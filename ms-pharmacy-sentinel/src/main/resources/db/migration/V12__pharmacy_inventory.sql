CREATE TABLE pharmacy_inventory (
    pharmacy_code VARCHAR(64) NOT NULL REFERENCES pharmacy_office(code),
    medication_id UUID NOT NULL REFERENCES medication_catalog(id),
    quantity BIGINT NOT NULL CHECK (quantity >= 0),
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (pharmacy_code, medication_id)
);

CREATE TABLE pharmacy_inventory_movement (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pharmacy_code VARCHAR(64) NOT NULL,
    medication_id UUID NOT NULL,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('INITIAL', 'RESTOCK', 'CORRECTION')),
    previous_quantity BIGINT CHECK (previous_quantity >= 0),
    new_quantity BIGINT NOT NULL CHECK (new_quantity >= 0),
    reason VARCHAR(500),
    actor_uid VARCHAR(64) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY (pharmacy_code, medication_id) REFERENCES pharmacy_inventory(pharmacy_code, medication_id)
);

CREATE INDEX pharmacy_inventory_movement_history
    ON pharmacy_inventory_movement (pharmacy_code, medication_id, id DESC);
