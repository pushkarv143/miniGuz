-- =====================================================================
-- Seed: permissions, roles and default role -> permission mapping.
-- The database is the source of truth; admins can change all of this
-- at runtime (except deleting system roles). Codes must match
-- com.miniGaj.com.iam.security.PermissionCodes.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Permissions (code = MODULE_ACTION)
-- ---------------------------------------------------------------------
INSERT INTO permissions (code, name, module, action, description) VALUES
    -- User management
    ('USER_VIEW',               'View users',                 'USER', 'VIEW',               'List and view user accounts'),
    ('USER_CREATE',             'Create users',               'USER', 'CREATE',             'Create / invite back-office users'),
    ('USER_UPDATE',             'Update users',               'USER', 'UPDATE',             'Edit users, activate/deactivate, lock/unlock, reset password'),
    ('USER_DELETE',             'Delete users',               'USER', 'DELETE',             'Soft-delete user accounts'),
    ('USER_ROLE_ASSIGN',        'Assign user roles',          'USER', 'ROLE_ASSIGN',        'Add or remove roles on a user'),
    ('USER_PERMISSION_ASSIGN',  'Assign user permissions',    'USER', 'PERMISSION_ASSIGN',  'Grant or deny individual permissions on a user'),
    ('USER_PRIVILEGED_MANAGE',  'Manage privileged users',    'USER', 'PRIVILEGED_MANAGE',  'Manage users holding privileged roles (e.g. SUPER_ADMIN) and assign privileged roles'),
    ('USER_SESSION_VIEW',       'View user sessions',         'USER', 'SESSION_VIEW',       'View login history and active sessions of users'),
    ('USER_SESSION_REVOKE',     'Revoke user sessions',       'USER', 'SESSION_REVOKE',     'Revoke sessions of other users'),
    -- Roles & permissions
    ('ROLE_VIEW',               'View roles',                 'ROLE', 'VIEW',               'List and view roles'),
    ('ROLE_CREATE',             'Create roles',               'ROLE', 'CREATE',             'Create new roles'),
    ('ROLE_UPDATE',             'Update roles',               'ROLE', 'UPDATE',             'Edit roles and their permissions'),
    ('ROLE_DELETE',             'Delete roles',               'ROLE', 'DELETE',             'Delete non-system roles'),
    ('PERMISSION_VIEW',         'View permissions',           'ROLE', 'PERMISSION_VIEW',    'List permissions'),
    ('PERMISSION_CREATE',       'Create permissions',         'ROLE', 'PERMISSION_CREATE',  'Define new permissions'),
    ('PERMISSION_UPDATE',       'Update permissions',         'ROLE', 'PERMISSION_UPDATE',  'Edit permission metadata / status'),
    -- Properties
    ('PROPERTY_VIEW',           'View properties',            'PROPERTY', 'VIEW',           'View property listings'),
    ('PROPERTY_SEARCH',         'Search properties',          'PROPERTY', 'SEARCH',         'Search property listings'),
    ('PROPERTY_CREATE',         'Create properties',          'PROPERTY', 'CREATE',         'Add property listings'),
    ('PROPERTY_UPDATE',         'Update properties',          'PROPERTY', 'UPDATE',         'Edit property listings'),
    ('PROPERTY_DELETE',         'Delete properties',          'PROPERTY', 'DELETE',         'Remove property listings'),
    ('PROPERTY_APPROVE',        'Approve properties',         'PROPERTY', 'APPROVE',        'Approve / publish property listings'),
    ('PROPERTY_IMAGE_UPLOAD',   'Upload property images',     'PROPERTY', 'IMAGE_UPLOAD',   'Upload property media'),
    ('PROPERTY_FAVORITE',       'Favorite properties',        'PROPERTY', 'FAVORITE',       'Save properties to favorites'),
    ('PROPERTY_INQUIRY_CREATE',   'Create property inquiries',  'PROPERTY', 'INQUIRY_CREATE',   'Send an inquiry about a property'),
    ('PROPERTY_INQUIRY_VIEW_OWN', 'View own inquiries',         'PROPERTY', 'INQUIRY_VIEW_OWN', 'View inquiries the user created'),
    -- Leads
    ('LEAD_VIEW',               'View leads',                 'LEAD', 'VIEW',               'View leads'),
    ('LEAD_CREATE',             'Create leads',               'LEAD', 'CREATE',             'Create leads'),
    ('LEAD_UPDATE',             'Update leads',               'LEAD', 'UPDATE',             'Update leads'),
    ('LEAD_ASSIGN',             'Assign leads',               'LEAD', 'ASSIGN',             'Assign leads to agents'),
    ('LEAD_DELETE',             'Delete leads',               'LEAD', 'DELETE',             'Delete leads'),
    -- Customers
    ('CUSTOMER_VIEW',           'View customers',             'CUSTOMER', 'VIEW',           'View customer records'),
    ('CUSTOMER_UPDATE',         'Update customers',           'CUSTOMER', 'UPDATE',         'Update customer records'),
    -- Bookings
    ('BOOKING_VIEW',            'View bookings',              'BOOKING', 'VIEW',            'View bookings'),
    ('BOOKING_CREATE',          'Create bookings',            'BOOKING', 'CREATE',          'Create bookings'),
    ('BOOKING_UPDATE',          'Update bookings',            'BOOKING', 'UPDATE',          'Update bookings'),
    ('BOOKING_CANCEL',          'Cancel bookings',            'BOOKING', 'CANCEL',          'Cancel bookings'),
    -- Payments
    ('PAYMENT_VIEW',            'View payments',              'PAYMENT', 'VIEW',            'View payments'),
    ('PAYMENT_CREATE',          'Create payments',            'PAYMENT', 'CREATE',          'Record payments'),
    ('PAYMENT_UPDATE',          'Update payments',            'PAYMENT', 'UPDATE',          'Update payments'),
    ('PAYMENT_REFUND',          'Refund payments',            'PAYMENT', 'REFUND',          'Issue refunds'),
    -- Reports
    ('REPORT_VIEW',             'View reports',               'REPORT', 'VIEW',             'View reports'),
    ('REPORT_EXPORT',           'Export reports',             'REPORT', 'EXPORT',           'Export reports'),
    -- Audit
    ('AUDIT_LOG_VIEW',          'View audit logs',            'AUDIT', 'VIEW',              'View the audit trail'),
    -- Settings
    ('SETTINGS_VIEW',           'View settings',              'SETTINGS', 'VIEW',           'View system settings'),
    ('SETTINGS_UPDATE',         'Update settings',            'SETTINGS', 'UPDATE',         'Change system settings'),
    -- Own profile (every authenticated user)
    ('PROFILE_VIEW_OWN',        'View own profile',           'PROFILE', 'VIEW_OWN',        'View own profile'),
    ('PROFILE_UPDATE_OWN',      'Update own profile',         'PROFILE', 'UPDATE_OWN',      'Update own profile');

-- ---------------------------------------------------------------------
-- Roles
-- ---------------------------------------------------------------------
INSERT INTO roles (name, description, user_type, system_role, privileged) VALUES
    ('SUPER_ADMIN',         'Full access to everything, including other admins', 'BACK_OFFICE', TRUE, TRUE),
    ('ADMIN',               'Administers users, roles and all business modules', 'BACK_OFFICE', TRUE, FALSE),
    ('SALES_MANAGER',       'Manages a sales team, its leads and bookings',      'BACK_OFFICE', TRUE, FALSE),
    ('SALES_AGENT',         'Works own leads and bookings',                      'BACK_OFFICE', TRUE, FALSE),
    ('PROPERTY_MANAGER',    'Manages property listings of a branch',             'BACK_OFFICE', TRUE, FALSE),
    ('FINANCE_MANAGER',     'Manages payments and refunds of a branch',          'BACK_OFFICE', TRUE, FALSE),
    ('FINANCE_EXECUTIVE',   'Records payments of a branch',                      'BACK_OFFICE', TRUE, FALSE),
    ('CUSTOMER_SUPPORT',    'Helps customers with accounts and bookings',        'BACK_OFFICE', TRUE, FALSE),
    ('MARKETING_MANAGER',   'Manages marketing team and campaign leads',         'BACK_OFFICE', TRUE, FALSE),
    ('MARKETING_EXECUTIVE', 'Works own marketing leads',                         'BACK_OFFICE', TRUE, FALSE),
    ('CUSTOMER',            'Default role for public website customers',         'CUSTOMER',    TRUE, FALSE);

-- ---------------------------------------------------------------------
-- Role -> permission mapping with scope
-- ---------------------------------------------------------------------

-- SUPER_ADMIN: every permission, ALL scope
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'ALL'
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'SUPER_ADMIN';

-- ADMIN: everything except privileged-user management and customer-only actions
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'ALL'
FROM roles r CROSS JOIN permissions p
WHERE r.name = 'ADMIN'
  AND p.code NOT IN ('USER_PRIVILEGED_MANAGE', 'PROPERTY_FAVORITE',
                     'PROPERTY_INQUIRY_CREATE', 'PROPERTY_INQUIRY_VIEW_OWN');

-- Everyone else: explicit list
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, m.scope
FROM (VALUES
    ('SALES_MANAGER', 'PROPERTY_VIEW',   'ALL'),
    ('SALES_MANAGER', 'PROPERTY_SEARCH', 'ALL'),
    ('SALES_MANAGER', 'LEAD_VIEW',       'TEAM'),
    ('SALES_MANAGER', 'LEAD_CREATE',     'TEAM'),
    ('SALES_MANAGER', 'LEAD_UPDATE',     'TEAM'),
    ('SALES_MANAGER', 'LEAD_ASSIGN',     'TEAM'),
    ('SALES_MANAGER', 'CUSTOMER_VIEW',   'TEAM'),
    ('SALES_MANAGER', 'BOOKING_VIEW',    'TEAM'),
    ('SALES_MANAGER', 'BOOKING_CREATE',  'TEAM'),
    ('SALES_MANAGER', 'BOOKING_UPDATE',  'TEAM'),
    ('SALES_MANAGER', 'REPORT_VIEW',     'TEAM'),

    ('SALES_AGENT', 'PROPERTY_VIEW',   'ALL'),
    ('SALES_AGENT', 'PROPERTY_SEARCH', 'ALL'),
    ('SALES_AGENT', 'LEAD_VIEW',       'OWN'),
    ('SALES_AGENT', 'LEAD_CREATE',     'OWN'),
    ('SALES_AGENT', 'LEAD_UPDATE',     'OWN'),
    ('SALES_AGENT', 'CUSTOMER_VIEW',   'OWN'),
    ('SALES_AGENT', 'BOOKING_VIEW',    'OWN'),
    ('SALES_AGENT', 'BOOKING_CREATE',  'OWN'),

    ('PROPERTY_MANAGER', 'PROPERTY_VIEW',         'BRANCH'),
    ('PROPERTY_MANAGER', 'PROPERTY_SEARCH',       'BRANCH'),
    ('PROPERTY_MANAGER', 'PROPERTY_CREATE',       'BRANCH'),
    ('PROPERTY_MANAGER', 'PROPERTY_UPDATE',       'BRANCH'),
    ('PROPERTY_MANAGER', 'PROPERTY_DELETE',       'BRANCH'),
    ('PROPERTY_MANAGER', 'PROPERTY_APPROVE',      'BRANCH'),
    ('PROPERTY_MANAGER', 'PROPERTY_IMAGE_UPLOAD', 'BRANCH'),
    ('PROPERTY_MANAGER', 'REPORT_VIEW',           'BRANCH'),

    ('FINANCE_MANAGER', 'PAYMENT_VIEW',   'BRANCH'),
    ('FINANCE_MANAGER', 'PAYMENT_CREATE', 'BRANCH'),
    ('FINANCE_MANAGER', 'PAYMENT_UPDATE', 'BRANCH'),
    ('FINANCE_MANAGER', 'PAYMENT_REFUND', 'BRANCH'),
    ('FINANCE_MANAGER', 'BOOKING_VIEW',   'BRANCH'),
    ('FINANCE_MANAGER', 'CUSTOMER_VIEW',  'BRANCH'),
    ('FINANCE_MANAGER', 'REPORT_VIEW',    'BRANCH'),
    ('FINANCE_MANAGER', 'REPORT_EXPORT',  'BRANCH'),

    ('FINANCE_EXECUTIVE', 'PAYMENT_VIEW',   'BRANCH'),
    ('FINANCE_EXECUTIVE', 'PAYMENT_CREATE', 'BRANCH'),
    ('FINANCE_EXECUTIVE', 'PAYMENT_UPDATE', 'OWN'),
    ('FINANCE_EXECUTIVE', 'BOOKING_VIEW',   'BRANCH'),

    ('CUSTOMER_SUPPORT', 'CUSTOMER_VIEW',   'ALL'),
    ('CUSTOMER_SUPPORT', 'CUSTOMER_UPDATE', 'ALL'),
    ('CUSTOMER_SUPPORT', 'PROPERTY_VIEW',   'ALL'),
    ('CUSTOMER_SUPPORT', 'PROPERTY_SEARCH', 'ALL'),
    ('CUSTOMER_SUPPORT', 'BOOKING_VIEW',    'ALL'),
    ('CUSTOMER_SUPPORT', 'LEAD_VIEW',       'ALL'),
    ('CUSTOMER_SUPPORT', 'LEAD_CREATE',     'ALL'),

    ('MARKETING_MANAGER', 'PROPERTY_VIEW',   'ALL'),
    ('MARKETING_MANAGER', 'PROPERTY_SEARCH', 'ALL'),
    ('MARKETING_MANAGER', 'LEAD_VIEW',       'TEAM'),
    ('MARKETING_MANAGER', 'LEAD_CREATE',     'TEAM'),
    ('MARKETING_MANAGER', 'LEAD_ASSIGN',     'TEAM'),
    ('MARKETING_MANAGER', 'REPORT_VIEW',     'TEAM'),
    ('MARKETING_MANAGER', 'REPORT_EXPORT',   'TEAM'),

    ('MARKETING_EXECUTIVE', 'PROPERTY_VIEW',   'ALL'),
    ('MARKETING_EXECUTIVE', 'PROPERTY_SEARCH', 'ALL'),
    ('MARKETING_EXECUTIVE', 'LEAD_VIEW',       'OWN'),
    ('MARKETING_EXECUTIVE', 'LEAD_CREATE',     'OWN'),

    ('CUSTOMER', 'PROPERTY_VIEW',             'ALL'),
    ('CUSTOMER', 'PROPERTY_SEARCH',           'ALL'),
    ('CUSTOMER', 'PROPERTY_FAVORITE',         'OWN'),
    ('CUSTOMER', 'PROPERTY_INQUIRY_CREATE',   'OWN'),
    ('CUSTOMER', 'PROPERTY_INQUIRY_VIEW_OWN', 'OWN')
) AS m (role_name, permission_code, scope)
JOIN roles r       ON r.name = m.role_name
JOIN permissions p ON p.code = m.permission_code;

-- Own-profile permissions for every role (SUPER_ADMIN / ADMIN already have them)
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'OWN'
FROM roles r CROSS JOIN permissions p
WHERE p.code IN ('PROFILE_VIEW_OWN', 'PROFILE_UPDATE_OWN')
  AND r.name NOT IN ('SUPER_ADMIN', 'ADMIN');
