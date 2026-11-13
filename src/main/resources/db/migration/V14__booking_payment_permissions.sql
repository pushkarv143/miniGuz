-- Phases 16-17 grants (seed-only, idempotent, re-applied by the tests after each reset).
--
-- Customers book units and pay for their OWN bookings. For bookings and payments,
-- OWN covers the buyer and the agent attributed to the sale.
INSERT INTO permissions (code, name, module, action, description) VALUES
    ('COMMISSION_VIEW',    'View commissions',    'COMMISSION', 'VIEW',    'View agent commissions'),
    ('COMMISSION_APPROVE', 'Approve commissions', 'COMMISSION', 'APPROVE', 'Approve accrued commissions for payout'),
    ('COMMISSION_PAY',     'Pay commissions',     'COMMISSION', 'PAY',     'Record commission payouts')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, m.scope
FROM (VALUES
    ('CUSTOMER',          'BOOKING_CREATE',     'OWN'),
    ('CUSTOMER',          'BOOKING_VIEW',       'OWN'),
    ('CUSTOMER',          'BOOKING_CANCEL',     'OWN'),
    ('CUSTOMER',          'PAYMENT_CREATE',     'OWN'),
    ('CUSTOMER',          'PAYMENT_VIEW',       'OWN'),
    ('SUPER_ADMIN',       'COMMISSION_VIEW',    'ALL'),
    ('SUPER_ADMIN',       'COMMISSION_APPROVE', 'ALL'),
    ('SUPER_ADMIN',       'COMMISSION_PAY',     'ALL'),
    ('ADMIN',             'COMMISSION_VIEW',    'ALL'),
    ('ADMIN',             'COMMISSION_APPROVE', 'ALL'),
    ('ADMIN',             'COMMISSION_PAY',     'ALL'),
    ('SALES_AGENT',       'COMMISSION_VIEW',    'OWN'),
    ('SALES_MANAGER',     'COMMISSION_VIEW',    'TEAM'),
    ('SALES_MANAGER',     'COMMISSION_APPROVE', 'TEAM'),
    ('FINANCE_MANAGER',   'COMMISSION_VIEW',    'BRANCH'),
    ('FINANCE_MANAGER',   'COMMISSION_APPROVE', 'BRANCH'),
    ('FINANCE_MANAGER',   'COMMISSION_PAY',     'BRANCH'),
    ('FINANCE_EXECUTIVE', 'COMMISSION_VIEW',    'BRANCH')
) AS m (role_name, permission_code, scope)
JOIN roles r       ON r.name = m.role_name
JOIN permissions p ON p.code = m.permission_code
ON CONFLICT (role_id, permission_id) DO NOTHING;
