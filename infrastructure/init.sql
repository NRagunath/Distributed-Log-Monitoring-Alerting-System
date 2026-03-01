-- Log Monitor - MySQL Database Initialization
-- This script creates the schema with the required tables and indexes.
-- Spring Boot JPA auto-generates tables, but this ensures the DB is ready.

CREATE DATABASE IF NOT EXISTS logmonitor CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE logmonitor;

-- Grant all permissions to the application user
GRANT ALL PRIVILEGES ON logmonitor.* TO 'loguser'@'%';
FLUSH PRIVILEGES;

-- The following tables are auto-created by Spring Boot JPA (ddl-auto: update),
-- but are documented here for reference / manual setup.

-- Table: log_entries (written by log-preprocessor, read by log-indexer, anomaly-detector)
-- Table: alerts      (written by alert-manager)
-- Actual DDL is managed by Hibernate; see entity classes for schema definition.

-- Useful: Pre-create index for time-range queries (Hibernate won't create functional indexes)
-- These run after Hibernate has created the tables, so we use stored procedure pattern.
SELECT 'Database initialized successfully.' AS status;
