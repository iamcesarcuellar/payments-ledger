-- Synthetic demo data for the local stack. Every organization and person here is fictional;
-- the story is set in Medellín. Every user signs in with the password "password".
-- Fixed identifiers and ON CONFLICT clauses make the script safe to run any number of times.
\set ON_ERROR_STOP on

BEGIN;

INSERT INTO identity.organizations (id, name, created_at, updated_at) VALUES
    ('019ac7a0-0000-7000-8000-000000000001', 'Demo Wallet SAS', now(), now()),
    ('019ac7a0-0000-7000-8000-000000000002', 'Demo Marketplace SAS', now(), now())
ON CONFLICT (id) DO NOTHING;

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

INSERT INTO identity.memberships (id, organization_id, user_id, role, created_at, updated_at)
SELECT m.id, m.organization_id, u.id, m.role, now(), now()
FROM (VALUES
    ('019ac7a0-0000-7000-8000-000000000201'::uuid, '019ac7a0-0000-7000-8000-000000000001'::uuid, 'demo@example.com', 'owner'),
    ('019ac7a0-0000-7000-8000-000000000202'::uuid, '019ac7a0-0000-7000-8000-000000000002'::uuid, 'demo@example.com', 'owner'),
    ('019ac7a0-0000-7000-8000-000000000203'::uuid, '019ac7a0-0000-7000-8000-000000000001'::uuid, 'admin@example.com', 'admin'),
    ('019ac7a0-0000-7000-8000-000000000204'::uuid, '019ac7a0-0000-7000-8000-000000000001'::uuid, 'operator@example.com', 'operator'),
    ('019ac7a0-0000-7000-8000-000000000205'::uuid, '019ac7a0-0000-7000-8000-000000000001'::uuid, 'viewer@example.com', 'viewer')
) AS m (id, organization_id, email, role)
JOIN identity.users u ON u.email = m.email
ON CONFLICT DO NOTHING;

COMMIT;
