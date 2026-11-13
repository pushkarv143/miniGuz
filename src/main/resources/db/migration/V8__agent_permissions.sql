-- Phase 12 permissions. Seed-only (re-applied by the tests after each reset),
-- idempotent so it can run on any database state.
--
-- AGENT_* scopes: OWN = the caller's own downline (agents below them in the
-- sponsor tree), TEAM / BRANCH = agents of that team / branch, ALL = everyone.
INSERT INTO permissions (code, name, module, action, description) VALUES
    ('AGENT_VIEW',      'View agents',       'AGENT',    'VIEW',    'View agents and their downline'),
    ('AGENT_CREATE',    'Onboard agents',    'AGENT',    'CREATE',  'Onboard new (sub-)agents'),
    ('AGENT_UPDATE',    'Update agents',     'AGENT',    'UPDATE',  'Change commission rate, suspend / reactivate agents'),
    ('AGENT_APPROVE',   'Approve agents',    'AGENT',    'APPROVE', 'Approve or reject agents waiting for approval'),
    ('CUSTOMER_CREATE', 'Onboard customers', 'CUSTOMER', 'CREATE',  'Create customer accounts on behalf of customers (offline onboarding)')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, m.scope
FROM (VALUES
    ('SUPER_ADMIN',      'AGENT_VIEW',      'ALL'),
    ('SUPER_ADMIN',      'AGENT_CREATE',    'ALL'),
    ('SUPER_ADMIN',      'AGENT_UPDATE',    'ALL'),
    ('SUPER_ADMIN',      'AGENT_APPROVE',   'ALL'),
    ('SUPER_ADMIN',      'CUSTOMER_CREATE', 'ALL'),
    ('ADMIN',            'AGENT_VIEW',      'ALL'),
    ('ADMIN',            'AGENT_CREATE',    'ALL'),
    ('ADMIN',            'AGENT_UPDATE',    'ALL'),
    ('ADMIN',            'AGENT_APPROVE',   'ALL'),
    ('ADMIN',            'CUSTOMER_CREATE', 'ALL'),
    ('SALES_MANAGER',    'AGENT_VIEW',      'TEAM'),
    ('SALES_MANAGER',    'AGENT_CREATE',    'TEAM'),
    ('SALES_MANAGER',    'AGENT_UPDATE',    'TEAM'),
    ('SALES_MANAGER',    'AGENT_APPROVE',   'TEAM'),
    ('SALES_MANAGER',    'CUSTOMER_CREATE', 'TEAM'),
    ('SALES_AGENT',      'AGENT_VIEW',      'OWN'),
    ('SALES_AGENT',      'AGENT_CREATE',    'OWN'),
    ('SALES_AGENT',      'CUSTOMER_CREATE', 'OWN'),
    ('CUSTOMER_SUPPORT', 'AGENT_VIEW',      'ALL')
) AS m (role_name, permission_code, scope)
JOIN roles r       ON r.name = m.role_name
JOIN permissions p ON p.code = m.permission_code
ON CONFLICT (role_id, permission_id) DO NOTHING;
