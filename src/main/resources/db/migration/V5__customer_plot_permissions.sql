-- Customers register and manage their OWN plots (/api/v1/plots): create them,
-- submit KYC and upload KYC media. OWN scope = only plots whose owner is the caller.
-- Kept separate from the schema migrations so tests can re-apply it after a reset.
INSERT INTO role_permissions (role_id, permission_id, scope)
SELECT r.id, p.id, 'OWN'
FROM roles r
JOIN permissions p ON p.code IN ('PROPERTY_CREATE', 'PROPERTY_UPDATE', 'PROPERTY_IMAGE_UPLOAD')
WHERE r.name = 'CUSTOMER'
ON CONFLICT DO NOTHING;
