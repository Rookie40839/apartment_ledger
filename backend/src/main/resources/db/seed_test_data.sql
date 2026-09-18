-- ==============================================================================
-- ApartmentLedger — Seed Test Data
-- Society, Admin, Resident, Flats, Billing Config, Expense Categories, Notices
-- ==============================================================================

-- 1. Create Society
INSERT INTO societies (
    id, name, apt_code_prefix, last_apt_code_seq, last_ticket_seq,
    address_street, address_city, address_state, address_pin,
    lat, lng, location_accuracy_m, flat_count_approx, status
) VALUES (
    '00000000-0000-0000-0000-000000000001',
    'Green Valley Heights',
    'GVH',
    2,
    0,
    '100 MG Road, Koramangala',
    'Bengaluru',
    'Karnataka',
    '560001',
    12.9716000,
    77.5946000,
    10,
    24,
    'ACTIVE'
) ON CONFLICT (id) DO NOTHING;

-- 2. Create Super Admin User (admin@apartmentledger.com / Admin@123)
INSERT INTO admins (
    id, society_id, full_name, email, mobile, password_hash, role, status, created_at
) VALUES (
    '10000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000001',
    'Vikram Sharma',
    'admin@apartmentledger.com',
    '9876543210',
    '$2a$12$yIUCayLAfuCoJDgB2Vl9huVA8xSsvv.krtxGJehd.EyCGQ1XqoeV6',
    'SUPER_ADMIN',
    'ACTIVE',
    NOW()
) ON CONFLICT (email) DO NOTHING;

-- 3. Create Sample Flats
INSERT INTO flats (id, society_id, flat_number, block, floor, status, created_at)
VALUES 
    ('20000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001', 'A-101', 'A', 1, 'OCCUPIED', NOW()),
    ('20000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000001', 'A-102', 'A', 1, 'OCCUPIED', NOW()),
    ('20000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000001', 'A-201', 'A', 2, 'VACANT', NOW()),
    ('20000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000001', 'B-101', 'B', 1, 'VACANT', NOW())
ON CONFLICT (id) DO NOTHING;

-- 4. Create Residents
-- Resident 1: Owner (resident@apartmentledger.com / Resident@123)
INSERT INTO residents (
    id, society_id, flat_id, apt_code, full_name, email, mobile,
    password_hash, ownership_type, move_in_date, status,
    reg_lat, reg_lng, reg_location_accuracy_m, reg_location_match, created_at
) VALUES (
    '30000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000001',
    '20000000-0000-0000-0000-000000000001',
    'GVH000001',
    'Priya Patel',
    'resident@apartmentledger.com',
    '9876543211',
    '$2a$12$hy24sYfVLHx2tOcV8gu6yOM7walMhxEST1P/83f2/gqh7d9dOMLiC',
    'OWNER',
    '2024-01-15',
    'ACTIVE',
    12.9716000, 77.5946000, 10, 'GREEN', NOW()
) ON CONFLICT (apt_code) DO NOTHING;

-- Resident 2: Tenant (tenant@apartmentledger.com / Resident@123)
INSERT INTO residents (
    id, society_id, flat_id, apt_code, full_name, email, mobile,
    password_hash, ownership_type, move_in_date, status,
    reg_lat, reg_lng, reg_location_accuracy_m, reg_location_match, created_at
) VALUES (
    '30000000-0000-0000-0000-000000000002',
    '00000000-0000-0000-0000-000000000001',
    '20000000-0000-0000-0000-000000000002',
    'GVH000002',
    'Rahul Verma',
    'tenant@apartmentledger.com',
    '9876543212',
    '$2a$12$hy24sYfVLHx2tOcV8gu6yOM7walMhxEST1P/83f2/gqh7d9dOMLiC',
    'TENANT',
    '2024-06-01',
    'ACTIVE',
    12.9716000, 77.5946000, 10, 'GREEN', NOW()
) ON CONFLICT (apt_code) DO NOTHING;

-- 5. Billing Configuration
INSERT INTO billing_config (
    id, society_id, default_maintenance_paise, due_day_of_month,
    late_fee_type, late_fee_value_paise, late_fee_effective_from, updated_at
) VALUES (
    '40000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000001',
    350000,
    10,
    'FLAT',
    20000,
    '2024-01-01',
    NOW()
) ON CONFLICT (society_id) DO NOTHING;

-- 6. Expense Categories
INSERT INTO expense_categories (id, society_id, name, monthly_budget_paise, is_default)
VALUES 
    ('50000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001', 'Repairs & Maintenance', 5000000, true),
    ('50000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-000000000001', 'Security Services', 4000000, true),
    ('50000000-0000-0000-0000-000000000003', '00000000-0000-0000-0000-000000000001', 'Electricity & Water', 3000000, true),
    ('50000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-000000000001', 'Housekeeping & Cleaning', 2500000, true)
ON CONFLICT (id) DO NOTHING;

-- 7. Welcome Notice
INSERT INTO notices (
    id, society_id, title, body, is_urgent, is_archived, posted_by, created_at
) VALUES (
    '60000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000001',
    'Welcome to Green Valley Heights!',
    'Welcome to our community portal. You can view your maintenance bills, make payments, track expenses, raise complaints, and stay updated with community notices.',
    false,
    false,
    '10000000-0000-0000-0000-000000000001',
    NOW()
) ON CONFLICT (id) DO NOTHING;
