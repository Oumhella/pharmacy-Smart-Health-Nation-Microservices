-- Comptes de démonstration G2. Données fictives, idempotentes, développement uniquement.
-- Les comptes ordinaires se connectent avec CIN + OTP; password_hash reste NULL.
-- Le SUPER_ADMIN est celui créé par SUPER_ADMIN_EMAIL/SUPER_ADMIN_PASSWORD au démarrage.

SET @now = UTC_TIMESTAMP(6);

INSERT INTO dgsn_citizen (cnie, status, nom, prenom, date_naissance, sexe) VALUES
 ('AA100001','VALID','SABER','Mohammed Aymane','1999-01-12','M'),
 ('AA100002','VALID','SABER','Aymane','2000-02-23','M'),
 ('AA100003','VALID','SABER','Mohamed','1998-03-14','M'),
 ('AA100004','VALID','SABER','Mohammed','1997-04-25','M'),
 ('AA100005','VALID','OUMHELLA','Abdellatif','1998-05-16','M'),
 ('AA100006','VALID','ELALLOUCHE','Zakariyae','1999-06-27','M'),
 ('AA100007','VALID','ABDALLATIF','Oum','2000-07-18','F'),
 ('AA100008','VALID','ELALLOUCHE','Zakaria','1997-08-09','M'),
 ('AA100009','VALID','SABER','Aymane','1996-09-20','M'),
 ('AA100010','VALID','OUMHELLA','Abdellatif','1995-10-11','M')
ON DUPLICATE KEY UPDATE nom=VALUES(nom), prenom=VALUES(prenom), status='VALID';

INSERT INTO patient (ins, cnie, nom, prenom, date_naissance, sexe, statut, organisme_amo, droits_ouverts, statut_ald) VALUES
 ('INS-DEMO-G2-001','AA100001','SABER','Mohammed Aymane','1999-01-12','M','QUALIFIEE','CNSS',b'1',b'0'),
 ('INS-DEMO-G2-002','AA100002','SABER','Aymane','2000-02-23','M','QUALIFIEE','CNOPS',b'1',b'0'),
 ('INS-DEMO-G2-003','AA100003','SABER','Mohamed','1998-03-14','M','QUALIFIEE','CNSS',b'1',b'1'),
 ('INS-DEMO-G2-004','AA100004','SABER','Mohammed','1997-04-25','M','QUALIFIEE','CNSS',b'1',b'0'),
 ('INS-DEMO-G2-005','AA100005','OUMHELLA','Abdellatif','1998-05-16','M','QUALIFIEE','CNOPS',b'1',b'0'),
 ('INS-DEMO-G2-006','AA100006','ELALLOUCHE','Zakariyae','1999-06-27','M','QUALIFIEE','CNSS',b'1',b'0'),
 ('INS-DEMO-G2-007','AA100007','ABDALLATIF','Oum','2000-07-18','F','QUALIFIEE','CNSS',b'1',b'0'),
 ('INS-DEMO-G2-008','AA100008','ELALLOUCHE','Zakaria','1997-08-09','M','QUALIFIEE','CNOPS',b'1',b'0'),
 ('INS-DEMO-G2-009','AA100009','SABER','Aymane','1996-09-20','M','QUALIFIEE','CNSS',b'1',b'0'),
 ('INS-DEMO-G2-010','AA100010','OUMHELLA','Abdellatif','1995-10-11','M','QUALIFIEE','CNSS',b'1',b'0')
ON DUPLICATE KEY UPDATE cnie=VALUES(cnie), statut='QUALIFIEE', droits_ouverts=b'1';

INSERT INTO users (nom, prenom, cin, email, password_hash, telephone, statut_compte, created_at, updated_at, created_by, updated_by) VALUES
 ('SABER','Mohammed Aymane','AA100001','saber.mohammedaymane@etu.uae.ac.ma',NULL,'0600000001','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('SABER','Aymane','AA100002','aymanesaber13@gmail.com',NULL,'0600000002','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('SABER','Mohamed','AA100003','aymanesaber15@gmail.com',NULL,'0600000003','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('SABER','Mohammed','AA100004','mohamedaymanesaber@gmail.com',NULL,'0600000004','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('SABER','Aymane','AA100005','sabermohammedaymane@gmail.com',NULL,'0600000005','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('OUMHELLA','Abdellatif','AA100006','mohammed.saberaymane@gmail.com',NULL,'0600000006','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('ELALLOUCHE','Zakariyae','AA100007','oumhella.abdellatif@etu.uae.ac.ma',NULL,'0600000007','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('ABDALLATIF','Oum','AA100008','elallouche.zakariyae@etu.uae.ac.ma',NULL,'0600000008','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('ELALLOUCHE','Zakaria','AA100009','abdellatifoum03@gmail.com',NULL,'0600000009','ACTIF',@now,@now,'G2-DEMO','G2-DEMO'),
 ('OUMHELLA','Abdellatif','AA100010','zelallouche@gmail.com',NULL,'0600000010','ACTIF',@now,@now,'G2-DEMO','G2-DEMO')
ON DUPLICATE KEY UPDATE nom=VALUES(nom), prenom=VALUES(prenom), telephone=VALUES(telephone), statut_compte='ACTIF';

-- 001/002/005 sont à la fois patients et pharmaciens.
INSERT IGNORE INTO user_roles (user_id, role)
SELECT id, 'PATIENT' FROM users WHERE email IN (
 'saber.mohammedaymane@etu.uae.ac.ma','aymanesaber13@gmail.com','aymanesaber15@gmail.com',
 'mohamedaymanesaber@gmail.com','sabermohammedaymane@gmail.com','mohammed.saberaymane@gmail.com',
 'oumhella.abdellatif@etu.uae.ac.ma','elallouche.zakariyae@etu.uae.ac.ma',
 'abdellatifoum03@gmail.com','zelallouche@gmail.com');

INSERT IGNORE INTO user_roles (user_id, role)
SELECT id, 'PHARMACIEN' FROM users WHERE email IN (
 'saber.mohammedaymane@etu.uae.ac.ma','aymanesaber13@gmail.com',
 'oumhella.abdellatif@etu.uae.ac.ma','elallouche.zakariyae@etu.uae.ac.ma');

INSERT IGNORE INTO user_roles (user_id, role)
SELECT id, 'ADMIN_PHARMACIE' FROM users WHERE email='abdellatifoum03@gmail.com';

INSERT IGNORE INTO pharmacien (user_id, inpe)
SELECT id, CONCAT('INPE', LPAD(id, 9, '0')) FROM users
WHERE email IN ('saber.mohammedaymane@etu.uae.ac.ma','aymanesaber13@gmail.com',
 'oumhella.abdellatif@etu.uae.ac.ma','elallouche.zakariyae@etu.uae.ac.ma');

INSERT IGNORE INTO compte_patient (user_id, patient_id)
SELECT u.id, p.id FROM users u JOIN patient p ON p.cnie=u.cin
WHERE u.email IN (
 'saber.mohammedaymane@etu.uae.ac.ma','aymanesaber13@gmail.com','aymanesaber15@gmail.com',
 'mohamedaymanesaber@gmail.com','sabermohammedaymane@gmail.com','mohammed.saberaymane@gmail.com',
 'oumhella.abdellatif@etu.uae.ac.ma','elallouche.zakariyae@etu.uae.ac.ma',
 'abdellatifoum03@gmail.com','zelallouche@gmail.com');

INSERT INTO consent_record (ins, care_allowed, ai_training_allowed, source, updated_by, updated_at)
SELECT ins, b'1', b'0', 'G1_FALLBACK', 'G2-DEMO', @now FROM patient
WHERE ins LIKE 'INS-DEMO-G2-%'
ON DUPLICATE KEY UPDATE care_allowed=b'1', updated_at=@now;
