-- Phase 14 grants (seed-only, idempotent, re-applied by the tests after each reset).
--
-- Agents and sales managers register plots for customers (assisted onboarding).
-- For plots, OWN covers the plot's owner AND the agent who registered it.
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, m.scope
FROM (VALUES
    ('SALES_AGENT',   'PROPERTY_CREATE',       'OWN'),
    ('SALES_AGENT',   'PROPERTY_UPDATE',       'OWN'),
    ('SALES_AGENT',   'PROPERTY_IMAGE_UPLOAD', 'OWN'),
    ('SALES_MANAGER', 'PROPERTY_CREATE',       'TEAM'),
    ('SALES_MANAGER', 'PROPERTY_UPDATE',       'TEAM'),
    ('SALES_MANAGER', 'PROPERTY_IMAGE_UPLOAD', 'TEAM')
) AS m (role_name, permission_code, scope)
JOIN roles r       ON r.name = m.role_name
JOIN permissions p ON p.code = m.permission_code
ON CONFLICT (role_id, permission_id) DO NOTHING;
