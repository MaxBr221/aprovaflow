-- Baseline migration do AprovaFlow.
-- Convenção do projeto: todos os timestamps devem usar TIMESTAMPTZ em UTC.

CREATE EXTENSION IF NOT EXISTS pgcrypto;
