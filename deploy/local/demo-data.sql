-- Synthetic demo data for the local stack: the people. Every person here is fictional; the story is
-- set in Medellín. Every user signs in with the password "password". Organizations, members, wallets
-- and entries have ledger rules, so demo-data.mjs creates them afterwards through the API.
-- Fixed identifiers and ON CONFLICT clauses make the script safe to run any number of times.
\set ON_ERROR_STOP on

BEGIN;

INSERT INTO identity.users (id, email, display_name, password_hash, created_at, updated_at) VALUES
    ('019ac7a0-0000-7000-8000-000000000101', 'demo@example.com', 'Valentina Restrepo',
     '{bcrypt}$2b$10$IxWNtKS8D3h5KMl7t/If3OebsuFroVIBlCLcsTagy8xRztzw.Dc9m', now(), now()),
    ('019ac7a0-0000-7000-8000-000000000102', 'admin@example.com', 'Santiago Ochoa',
     '{bcrypt}$2b$10$IxWNtKS8D3h5KMl7t/If3OebsuFroVIBlCLcsTagy8xRztzw.Dc9m', now(), now()),
    ('019ac7a0-0000-7000-8000-000000000103', 'operator@example.com', 'Daniela Arango',
     '{bcrypt}$2b$10$IxWNtKS8D3h5KMl7t/If3OebsuFroVIBlCLcsTagy8xRztzw.Dc9m', now(), now()),
    ('019ac7a0-0000-7000-8000-000000000104', 'viewer@example.com', 'Mateo Zuluaga',
     '{bcrypt}$2b$10$IxWNtKS8D3h5KMl7t/If3OebsuFroVIBlCLcsTagy8xRztzw.Dc9m', now(), now())
ON CONFLICT (email) DO NOTHING;

COMMIT;
