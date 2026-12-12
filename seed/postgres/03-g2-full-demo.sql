-- Catalogue, officines, stocks et dossiers de démonstration G2.
-- Idempotent; développement uniquement.
BEGIN;

INSERT INTO medication_catalog (id, system, code, international_nonproprietary_name, brand_name, strength,
 pharmaceutical_form, atc_code, dispensing_unit, product_class, ordonnance_requise, active) VALUES
 (md5('g2-med-paracetamol')::uuid,'http://www.whocc.no/atc','G2-N02BE01','Paracétamol','Doliprane','500 mg','Comprimé','N02BE01','Boîte','Analgesiques',false,true),
 (md5('g2-med-amoxicillin')::uuid,'http://www.whocc.no/atc','G2-J01CA04','Amoxicilline','Clamoxyl','1 g','Comprimé','J01CA04','Boîte','Antibiotiques',true,true),
 (md5('g2-med-metformin')::uuid,'http://www.whocc.no/atc','G2-A10BA02','Metformine','Glucophage','850 mg','Comprimé','A10BA02','Boîte','Antidiabetiques',true,true),
 (md5('g2-med-cetirizine')::uuid,'http://www.whocc.no/atc','G2-R06AE07','Cétirizine','Zyrtec','10 mg','Comprimé','R06AE07','Boîte','Antihistaminiques',false,true),
 (md5('g2-med-insulin')::uuid,'DEMO','G2-INSULIN','Insuline','Insuline Démo','100 UI/ml','Injectable',NULL,'Flacon','Antidiabetiques',true,true)
ON CONFLICT (system, code) DO NOTHING;

INSERT INTO pharmacy_office (code,name,address,region_code,province_code,commune_code,phone,active,latitude,longitude,sector) VALUES
 ('G2-CAS-MAARIF','Pharmacie G2 Maarif','Boulevard Zerktouni, Casablanca','CASABLANCA-SETTAT','CAS','CASABLANCA','0522000001',true,33.5890,-7.6320,'PRIVATE'),
 ('G2-RAB-AGDAL','Pharmacie G2 Agdal','Avenue Fal Ould Oumeir, Rabat','RABAT-SALE-KENITRA','RAB','RABAT','0537000002',true,34.0209,-6.8416,'PRIVATE'),
 ('G2-FES-MEDINA','Pharmacie G2 Fès Médina','Talaa Kebira, Fès','FES-MEKNES','FES','FES','0535000003',true,34.0640,-4.9730,'PRIVATE'),
 ('G2-TET-CENTRE','Pharmacie G2 Tétouan Centre','Avenue Mohammed V, Tétouan','TANGER-TETOUAN-AL-HOCEIMA','TET','TETOUAN','0539000004',true,35.5711,-5.3724,'PRIVATE')
ON CONFLICT (code) DO NOTHING;

INSERT INTO pharmacy_inventory (pharmacy_code, medication_id, quantity, updated_at)
SELECT p.code,m.id, CASE WHEN m.code='G2-J01CA04' AND p.code='G2-CAS-MAARIF' THEN 0 ELSE 25 END, CURRENT_TIMESTAMP
FROM pharmacy_office p CROSS JOIN medication_catalog m
WHERE p.code LIKE 'G2-%' AND m.code LIKE 'G2-%'
ON CONFLICT (pharmacy_code, medication_id) DO NOTHING;

INSERT INTO pharmacy_inventory_movement (pharmacy_code, medication_id, kind, new_quantity, reason, actor_uid, occurred_at)
SELECT i.pharmacy_code,i.medication_id,'INITIAL',i.quantity,'Initialisation G2','seed-g2',i.updated_at
FROM pharmacy_inventory i
JOIN pharmacy_office p ON p.code=i.pharmacy_code
JOIN medication_catalog m ON m.id=i.medication_id
WHERE p.code LIKE 'G2-%' AND m.code LIKE 'G2-%'
  AND NOT EXISTS (SELECT 1 FROM pharmacy_inventory_movement x WHERE x.pharmacy_code=i.pharmacy_code AND x.medication_id=i.medication_id AND x.reason='Initialisation G2');

INSERT INTO sentinel_enrollment (id,pharmacy_code,enrolled_at,enrolled_by)
SELECT md5('g2-enrollment-'||code)::uuid, code, CURRENT_TIMESTAMP - interval '30 days','seed-g2'
FROM pharmacy_office WHERE code LIKE 'G2-%'
ON CONFLICT DO NOTHING;

INSERT INTO shortage_report (id,pharmacy_code,medication_system,medication_code,availability,status,reporter_uid,reported_at)
VALUES
 (md5('g2-shortage-cas-amox')::uuid,'G2-CAS-MAARIF','http://www.whocc.no/atc','G2-J01CA04','OUT_OF_STOCK','REPORTED','seed-g2',CURRENT_TIMESTAMP),
 (md5('g2-shortage-rab-amox')::uuid,'G2-RAB-AGDAL','http://www.whocc.no/atc','G2-J01CA04','LOW_STOCK','REPORTED','seed-g2',CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

INSERT INTO private_pharmacy_application (id,external_request_id,form_payload,status,submitted_at)
VALUES
 (md5('g2-application-received')::uuid,'G2-APPLICATION-RECEIVED',jsonb_build_object('name','Pharmacie Démo Tanger','email','zelallouche@gmail.com','region','TANGER-TETOUAN-AL-HOCEIMA','province','TET','commune','TETOUAN','cin','AA100010'),'RECEIVED',CURRENT_TIMESTAMP),
 (md5('g2-application-review')::uuid,'G2-APPLICATION-REVIEW',jsonb_build_object('name','Pharmacie Démo Rabat','email','abdellatifoum03@gmail.com','region','RABAT-SALE-KENITRA','province','RAB','commune','RABAT','cin','AA100009'),'UNDER_REVIEW',CURRENT_TIMESTAMP)
ON CONFLICT (external_request_id) DO NOTHING;

COMMIT;
