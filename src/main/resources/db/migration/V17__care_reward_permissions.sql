-- Phase 18 permissions (seed-only, idempotent, re-applied by the tests after each reset).
--
-- CARE_*: OWN = the customer's own contracts / the inspector's assigned ones.
INSERT INTO permissions (code, name, module, action, description) VALUES
    ('CARE_REQUEST', 'Request property care',   'CARE',   'REQUEST', 'Ask for a care contract on own land'),
    ('CARE_VIEW',    'View care contracts',     'CARE',   'VIEW',    'View care contracts and inspections'),
    ('CARE_MANAGE',  'Manage care contracts',   'CARE',   'MANAGE',  'Activate, assign inspectors, cancel'),
    ('CARE_INSPECT', 'Record inspections',      'CARE',   'INSPECT', 'Record site inspections'),
    ('REWARD_MANAGE','Manage rewards',          'REWARD', 'MANAGE',  'Bonus campaigns, grants and redemptions'),
    ('PORTFOLIO_VALUE', 'Record plot valuations', 'PORTFOLIO', 'VALUE', 'Record current market values of plots')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, m.scope
FROM (VALUES
    ('SUPER_ADMIN',      'CARE_REQUEST',    'ALL'),
    ('SUPER_ADMIN',      'CARE_VIEW',       'ALL'),
    ('SUPER_ADMIN',      'CARE_MANAGE',     'ALL'),
    ('SUPER_ADMIN',      'CARE_INSPECT',    'ALL'),
    ('SUPER_ADMIN',      'REWARD_MANAGE',   'ALL'),
    ('SUPER_ADMIN',      'PORTFOLIO_VALUE', 'ALL'),
    ('ADMIN',            'CARE_VIEW',       'ALL'),
    ('ADMIN',            'CARE_MANAGE',     'ALL'),
    ('ADMIN',            'CARE_INSPECT',    'ALL'),
    ('ADMIN',            'REWARD_MANAGE',   'ALL'),
    ('ADMIN',            'PORTFOLIO_VALUE', 'ALL'),
    ('PROPERTY_MANAGER', 'CARE_VIEW',       'BRANCH'),
    ('PROPERTY_MANAGER', 'CARE_MANAGE',     'BRANCH'),
    ('PROPERTY_MANAGER', 'CARE_INSPECT',    'BRANCH'),
    ('PROPERTY_MANAGER', 'PORTFOLIO_VALUE', 'BRANCH'),
    ('SALES_AGENT',      'CARE_VIEW',       'OWN'),
    ('SALES_AGENT',      'CARE_INSPECT',    'OWN'),
    ('CUSTOMER_SUPPORT', 'CARE_VIEW',       'ALL'),
    ('CUSTOMER',         'CARE_REQUEST',    'OWN'),
    ('CUSTOMER',         'CARE_VIEW',       'OWN')
) AS m (role_name, permission_code, scope)
JOIN roles r       ON r.name = m.role_name
JOIN permissions p ON p.code = m.permission_code
ON CONFLICT (role_id, permission_id) DO NOTHING;
