-- Citizen's demo form includes Salé, which was missing from Sentinel's
-- canonical territory seed. Private application codes are normalized to
-- Sentinel's hyphenated region codes before this relationship is checked.
INSERT INTO pharmacy_territory (province_code, region_code) VALUES
    ('SALE', 'RABAT-SALE-KENITRA')
ON CONFLICT (province_code) DO NOTHING;
