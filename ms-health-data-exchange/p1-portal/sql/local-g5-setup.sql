-- Local development only. Run against a fresh MySQL installation.
-- P2 tables are copied from the official G5 schema; Scribe owns its Flyway migrations.
-- Discharge uses H2 in this configuration and is deliberately not initialized here.
SET NAMES utf8mb4;
SET time_zone = '+00:00';
CREATE DATABASE IF NOT EXISTS exchange_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE DATABASE IF NOT EXISTS scribe_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE exchange_db;
CREATE TABLE IF NOT EXISTS exchange_requests (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    patient_ins VARCHAR(64) NOT NULL,
    encounter_id VARCHAR(100) NULL,
    requesting_doctor_inpe VARCHAR(64) NOT NULL,
    source_hospital_id VARCHAR(64) NOT NULL,
    target_hospital_id VARCHAR(64) NOT NULL,
    document_reference VARCHAR(255) NULL,
    reason VARCHAR(500) NOT NULL,
    status ENUM('PENDING','AWAITING_AUTHORIZATION','AUTHORIZED','REJECTED','EXPIRED','COMPLETED','FAILED') NOT NULL DEFAULT 'PENDING',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    INDEX idx_exchange_patient (patient_ins),
    INDEX idx_exchange_doctor_hospital (requesting_doctor_inpe, target_hospital_id, status),
    INDEX idx_exchange_status_created (status, created_at)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS exchange_request_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    request_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(60) NOT NULL,
    actor_id VARCHAR(100) NULL,
    details VARCHAR(500) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    CONSTRAINT fk_exchange_event_request FOREIGN KEY (request_id) REFERENCES exchange_requests(id) ON DELETE RESTRICT ON UPDATE CASCADE,
    INDEX idx_exchange_event_request_date (request_id, created_at)
) ENGINE=InnoDB;
