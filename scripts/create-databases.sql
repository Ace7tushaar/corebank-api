-- Local development only. 'corebank' is a dev-only placeholder password.
-- Run from the repository root:
-- psql -U postgres -h localhost -f scripts/create-databases.sql

SELECT 'CREATE ROLE corebank LOGIN PASSWORD ''corebank'''
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'corebank')\gexec

SELECT 'CREATE DATABASE corebank OWNER corebank'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'corebank')\gexec

SELECT 'CREATE DATABASE corebank_test OWNER corebank'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'corebank_test')\gexec
