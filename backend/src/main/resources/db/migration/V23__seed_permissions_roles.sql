-- =====================================================================
-- V23 : Permission catalog + default tenant, roles and reference data.
-- The admin user itself is created by TenantBootstrapRunner so the
-- password is hashed with the application's PasswordEncoder (BCrypt 12).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Permission catalog : MODULE_ACTION
-- ---------------------------------------------------------------------
INSERT INTO permissions (code, module, action, description)
SELECT m.module || '_' || a.action,
       m.module,
       a.action,
       a.action || ' permission for ' || m.module
FROM (VALUES
    ('USER'),('ROLE'),('BRANCH'),('DEPARTMENT'),('DESIGNATION'),('TEAM'),
    ('LEAD'),('LEAD_SETTING'),('CALL'),('FOLLOW_UP'),('CALL_SCRIPT'),('CAMPAIGN'),
    ('CUSTOMER'),('DEAL'),('PIPELINE'),('PRODUCT'),('QUOTATION'),('VISIT'),('MEETING'),('TARGET'),
    ('EMPLOYEE'),('ATTENDANCE'),('SHIFT'),('LEAVE'),('HOLIDAY'),('SALARY'),('PAYSLIP'),
    ('TASK'),('DSR'),('TEMPLATE'),('MESSAGE'),
    ('PATIENT'),('PRESCRIPTION'),('DOCTOR'),
    ('MEDICINE'),('INVENTORY'),('SUPPLIER'),('PURCHASE_ORDER'),('GRN'),
    ('ORDER'),('PAYMENT'),('INVOICE'),('REFUND'),('COUPON'),
    ('SHIPMENT'),('DELIVERY_AGENT'),('RETURN'),
    ('REFILL'),('APPOINTMENT'),('CONSULTATION'),
    ('TICKET'),('ADVERSE_EVENT'),('DRUG_REGISTER'),('LICENSE'),
    ('ASSET'),('ANNOUNCEMENT'),('POLICY'),
    ('REPORT'),('MIS'),('SAVED_REPORT'),('SETTING'),('AUDIT'),('FILE')
) AS m(module)
CROSS JOIN (VALUES ('VIEW'),('CREATE'),('EDIT'),('DELETE'),('EXPORT')) AS a(action);

-- Action-specific permissions that are not plain CRUD
INSERT INTO permissions (code, module, action, description) VALUES
    ('LEAD_ASSIGN',            'LEAD',           'ASSIGN',   'Assign or reassign leads'),
    ('LEAD_IMPORT',            'LEAD',           'IMPORT',   'Bulk import leads from Excel/CSV'),
    ('LEAD_VIEW_ALL',          'LEAD',           'VIEW_ALL', 'See leads beyond own data scope'),
    ('LEAD_MERGE',             'LEAD',           'MERGE',    'Merge duplicate leads'),
    ('LEAD_CONVERT',           'LEAD',           'CONVERT',  'Convert lead to patient or customer'),
    ('CALL_RECORDING_VIEW',    'CALL_RECORDING', 'VIEW',     'List call recordings'),
    ('CALL_RECORDING_PLAY',    'CALL_RECORDING', 'PLAY',     'Play a call recording'),
    ('CALL_RECORDING_UPLOAD',  'CALL_RECORDING', 'UPLOAD',   'Upload a call recording'),
    ('CALL_RECORDING_DOWNLOAD','CALL_RECORDING', 'DOWNLOAD', 'Download a call recording'),
    ('CALL_RECORDING_DELETE',  'CALL_RECORDING', 'DELETE',   'Delete a call recording'),
    ('DEAL_CHANGE_STAGE',      'DEAL',           'APPROVE',  'Move a deal across pipeline stages'),
    ('ATTENDANCE_APPROVE',     'ATTENDANCE',     'APPROVE',  'Approve or correct attendance'),
    ('ATTENDANCE_CLOCK',       'ATTENDANCE',     'CLOCK',    'Clock in and out'),
    ('LEAVE_APPROVE',          'LEAVE',          'APPROVE',  'Approve or reject leave requests'),
    ('PAYSLIP_GENERATE',       'PAYSLIP',        'APPROVE',  'Run payroll and generate payslips'),
    ('DSR_REVIEW',             'DSR',            'APPROVE',  'Review daily work reports'),
    ('PATIENT_CONSENT_MANAGE', 'PATIENT',        'CONSENT',  'Record or withdraw patient consent'),
    ('PATIENT_HEALTH_VIEW',    'PATIENT',        'VIEW_PHI', 'View conditions, allergies and notes'),
    ('PRESCRIPTION_VERIFY',    'PRESCRIPTION',   'VERIFY',   'Pharmacist verification of prescriptions'),
    ('PRESCRIPTION_UPLOAD',    'PRESCRIPTION',   'UPLOAD',   'Upload a prescription'),
    ('INVENTORY_ADJUST',       'INVENTORY',      'ADJUST',   'Manual stock adjustment with reason'),
    ('INVENTORY_RECALL',       'INVENTORY',      'RECALL',   'Mark a batch recalled'),
    ('GRN_POST',               'GRN',            'APPROVE',  'Post a goods receipt into stock'),
    ('PURCHASE_ORDER_APPROVE', 'PURCHASE_ORDER', 'APPROVE',  'Approve a purchase order'),
    ('ORDER_STATUS_CHANGE',    'ORDER',          'STATUS',   'Change order status'),
    ('ORDER_CANCEL',           'ORDER',          'CANCEL',   'Cancel an order'),
    ('INVOICE_GENERATE',       'INVOICE',        'GENERATE', 'Generate a GST invoice'),
    ('INVOICE_CANCEL',         'INVOICE',        'CANCEL',   'Cancel an issued invoice'),
    ('REFUND_APPROVE',         'REFUND',         'APPROVE',  'Approve a refund or credit note'),
    ('SHIPMENT_STATUS_CHANGE', 'SHIPMENT',       'STATUS',   'Update shipment status'),
    ('TICKET_ASSIGN',          'TICKET',         'ASSIGN',   'Assign support tickets'),
    ('TICKET_ESCALATE',        'TICKET',         'ESCALATE', 'Escalate a support ticket'),
    ('ASSET_ASSIGN',           'ASSET',          'ASSIGN',   'Assign or return an asset'),
    ('POLICY_ACKNOWLEDGE',     'POLICY',         'ACK',      'Acknowledge a policy version'),
    ('POLICY_TRACK',           'POLICY',         'TRACK',    'See who has acknowledged a policy'),
    ('CHAT_VIEW',              'CHAT',           'VIEW',     'Use internal chat'),
    ('CHAT_CREATE',            'CHAT',           'CREATE',   'Create chat rooms and send messages'),
    ('CHAT_EXPORT',            'CHAT',           'EXPORT',   'Export chat history (admin only)'),
    ('CHAT_DELETE',            'CHAT',           'DELETE',   'Delete chat messages or rooms (admin only)'),
    ('RTC_CALL_START',         'RTC_CALL',       'CREATE',   'Start a voice or video call'),
    ('RTC_CALL_HISTORY',       'RTC_CALL',       'VIEW',     'See call history'),
    ('RTC_CALL_RECORD',        'RTC_CALL',       'RECORD',   'Record a WebRTC call (with consent)'),
    ('CELEBRATION_VIEW',       'CELEBRATION',    'VIEW',     'See birthdays and work anniversaries'),
    ('NOTIFICATION_VIEW',      'NOTIFICATION',   'VIEW',     'See own notifications'),
    ('BACKUP_MANAGE',          'BACKUP',         'MANAGE',   'Trigger and inspect backups'),
    ('TENANT_MANAGE',          'TENANT',         'MANAGE',   'Manage tenant profile and branding');

-- ---------------------------------------------------------------------
-- 2. Default tenant
-- ---------------------------------------------------------------------
INSERT INTO tenants (code, name, legal_name, city, state, state_code, timezone, currency, status)
VALUES ('default', 'Demo Pharmacy CRM', 'Demo Healthcare Private Limited',
        'Pune', 'Maharashtra', '27', 'Asia/Kolkata', 'INR', 'ACTIVE');

-- ---------------------------------------------------------------------
-- 3. Roles (the 11 roles from the blueprint) + data scope
-- ---------------------------------------------------------------------
INSERT INTO roles (tenant_id, code, name, description, data_scope, is_system, rank_order)
SELECT t.id, r.code, r.name, r.description, r.data_scope, true, r.rank_order
FROM tenants t
CROSS JOIN (VALUES
    ('ADMIN',               'Admin / Owner',       'Full access to everything',                 'ALL',    10),
    ('MANAGER',             'Manager',             'Branch-wide access and approvals',          'BRANCH', 20),
    ('TEAM_LEADER',         'Team Leader',         'Own team data and performance',             'TEAM',   30),
    ('SALES_EXECUTIVE',     'Sales Executive',     'Own customers, deals and visits',           'OWN',    40),
    ('TELECALLER',          'Telecaller',          'Own assigned leads and calls',              'OWN',    40),
    ('HR',                  'HR',                  'Employee, attendance, leave and payroll',   'ALL',    30),
    ('PHARMACIST',          'Pharmacist',          'Prescription verification and dispensing',  'ALL',    30),
    ('INVENTORY_MANAGER',   'Inventory Manager',   'Stock, purchase and suppliers',             'ALL',    30),
    ('BILLING',             'Billing / Accounts',  'Invoices, payments and refunds',            'ALL',    30),
    ('DELIVERY_COORDINATOR','Delivery Coordinator','Shipments, returns and delivery agents',    'ALL',    40),
    ('DOCTOR',              'Doctor',              'Appointments, consultations, e-prescriptions','OWN',  40)
) AS r(code, name, description, data_scope, rank_order)
WHERE t.code = 'default';

-- ---------------------------------------------------------------------
-- 4. Role -> permission mapping
-- ---------------------------------------------------------------------
-- ADMIN: everything
INSERT INTO role_permissions (tenant_id, role_id, permission_id)
SELECT r.tenant_id, r.id, p.id
FROM roles r CROSS JOIN permissions p
WHERE r.code = 'ADMIN';

-- Shared baseline every authenticated role needs
CREATE TEMP TABLE tmp_role_perm (role_code varchar(50), perm_pattern varchar(80)) ON COMMIT DROP;

INSERT INTO tmp_role_perm (role_code, perm_pattern)
SELECT r.code, p.pattern
FROM (VALUES ('MANAGER'),('TEAM_LEADER'),('SALES_EXECUTIVE'),('TELECALLER'),('HR'),('PHARMACIST'),
             ('INVENTORY_MANAGER'),('BILLING'),('DELIVERY_COORDINATOR'),('DOCTOR')) AS r(code)
CROSS JOIN (VALUES
    ('NOTIFICATION_VIEW'),('CHAT_VIEW'),('CHAT_CREATE'),('RTC_CALL_START'),('RTC_CALL_HISTORY'),
    ('ANNOUNCEMENT_VIEW'),('POLICY_VIEW'),('POLICY_ACKNOWLEDGE'),('CELEBRATION_VIEW'),
    ('ATTENDANCE_VIEW'),('ATTENDANCE_CLOCK'),('LEAVE_VIEW'),('LEAVE_CREATE'),
    ('PAYSLIP_VIEW'),('TASK_VIEW'),('TASK_CREATE'),('TASK_EDIT'),('DSR_VIEW'),('DSR_CREATE'),
    ('ASSET_VIEW'),('FILE_VIEW')
) AS p(pattern);

INSERT INTO tmp_role_perm (role_code, perm_pattern) VALUES
    -- Telecaller
    ('TELECALLER','LEAD_VIEW'),('TELECALLER','LEAD_CREATE'),('TELECALLER','LEAD_EDIT'),
    ('TELECALLER','LEAD_CONVERT'),('TELECALLER','CALL_VIEW'),('TELECALLER','CALL_CREATE'),
    ('TELECALLER','CALL_EDIT'),('TELECALLER','CALL_RECORDING_UPLOAD'),('TELECALLER','CALL_RECORDING_VIEW'),
    ('TELECALLER','FOLLOW_UP_VIEW'),('TELECALLER','FOLLOW_UP_CREATE'),('TELECALLER','FOLLOW_UP_EDIT'),
    ('TELECALLER','CALL_SCRIPT_VIEW'),('TELECALLER','CAMPAIGN_VIEW'),
    ('TELECALLER','PATIENT_VIEW'),('TELECALLER','PATIENT_CREATE'),('TELECALLER','PATIENT_EDIT'),
    ('TELECALLER','PATIENT_CONSENT_MANAGE'),
    ('TELECALLER','PRESCRIPTION_VIEW'),('TELECALLER','PRESCRIPTION_UPLOAD'),('TELECALLER','PRESCRIPTION_CREATE'),
    ('TELECALLER','MEDICINE_VIEW'),('TELECALLER','INVENTORY_VIEW'),
    ('TELECALLER','ORDER_VIEW'),('TELECALLER','ORDER_CREATE'),('TELECALLER','ORDER_EDIT'),
    ('TELECALLER','REFILL_VIEW'),('TELECALLER','REFILL_CREATE'),('TELECALLER','REFILL_EDIT'),
    ('TELECALLER','TEMPLATE_VIEW'),('TELECALLER','MESSAGE_CREATE'),('TELECALLER','MESSAGE_VIEW'),
    ('TELECALLER','TICKET_VIEW'),('TELECALLER','TICKET_CREATE'),
    -- Team Leader = telecaller scope + team oversight
    ('TEAM_LEADER','LEAD_VIEW'),('TEAM_LEADER','LEAD_CREATE'),('TEAM_LEADER','LEAD_EDIT'),
    ('TEAM_LEADER','LEAD_ASSIGN'),('TEAM_LEADER','LEAD_EXPORT'),('TEAM_LEADER','LEAD_MERGE'),
    ('TEAM_LEADER','CALL_VIEW'),('TEAM_LEADER','CALL_CREATE'),('TEAM_LEADER','CALL_EXPORT'),
    ('TEAM_LEADER','CALL_RECORDING_VIEW'),('TEAM_LEADER','CALL_RECORDING_PLAY'),
    ('TEAM_LEADER','FOLLOW_UP_VIEW'),('TEAM_LEADER','FOLLOW_UP_CREATE'),('TEAM_LEADER','FOLLOW_UP_EDIT'),
    ('TEAM_LEADER','CAMPAIGN_VIEW'),('TEAM_LEADER','CAMPAIGN_CREATE'),('TEAM_LEADER','CAMPAIGN_EDIT'),
    ('TEAM_LEADER','CALL_SCRIPT_VIEW'),('TEAM_LEADER','PATIENT_VIEW'),('TEAM_LEADER','ORDER_VIEW'),
    ('TEAM_LEADER','REPORT_VIEW'),('TEAM_LEADER','MIS_VIEW'),('TEAM_LEADER','SAVED_REPORT_VIEW'),
    ('TEAM_LEADER','SAVED_REPORT_CREATE'),('TEAM_LEADER','DSR_REVIEW'),('TEAM_LEADER','TARGET_VIEW'),
    -- Manager
    ('MANAGER','LEAD_VIEW'),('MANAGER','LEAD_CREATE'),('MANAGER','LEAD_EDIT'),('MANAGER','LEAD_DELETE'),
    ('MANAGER','LEAD_ASSIGN'),('MANAGER','LEAD_IMPORT'),('MANAGER','LEAD_EXPORT'),('MANAGER','LEAD_VIEW_ALL'),
    ('MANAGER','LEAD_SETTING_VIEW'),('MANAGER','LEAD_SETTING_EDIT'),
    ('MANAGER','CALL_VIEW'),('MANAGER','CALL_EXPORT'),('MANAGER','CALL_RECORDING_VIEW'),
    ('MANAGER','CALL_RECORDING_PLAY'),('MANAGER','FOLLOW_UP_VIEW'),
    ('MANAGER','CAMPAIGN_VIEW'),('MANAGER','CAMPAIGN_CREATE'),('MANAGER','CAMPAIGN_EDIT'),
    ('MANAGER','CUSTOMER_VIEW'),('MANAGER','CUSTOMER_CREATE'),('MANAGER','CUSTOMER_EDIT'),
    ('MANAGER','DEAL_VIEW'),('MANAGER','DEAL_CREATE'),('MANAGER','DEAL_EDIT'),('MANAGER','DEAL_CHANGE_STAGE'),
    ('MANAGER','QUOTATION_VIEW'),('MANAGER','QUOTATION_CREATE'),('MANAGER','QUOTATION_EDIT'),
    ('MANAGER','TARGET_VIEW'),('MANAGER','TARGET_CREATE'),('MANAGER','TARGET_EDIT'),
    ('MANAGER','VISIT_VIEW'),('MANAGER','MEETING_VIEW'),('MANAGER','PRODUCT_VIEW'),
    ('MANAGER','EMPLOYEE_VIEW'),('MANAGER','ATTENDANCE_APPROVE'),('MANAGER','LEAVE_APPROVE'),
    ('MANAGER','TASK_DELETE'),('MANAGER','DSR_REVIEW'),('MANAGER','PATIENT_VIEW'),
    ('MANAGER','ORDER_VIEW'),('MANAGER','ORDER_EXPORT'),('MANAGER','INVOICE_VIEW'),
    ('MANAGER','INVENTORY_VIEW'),('MANAGER','MEDICINE_VIEW'),('MANAGER','TICKET_VIEW'),
    ('MANAGER','TICKET_ASSIGN'),('MANAGER','REPORT_VIEW'),('MANAGER','REPORT_EXPORT'),
    ('MANAGER','MIS_VIEW'),('MANAGER','MIS_EXPORT'),('MANAGER','SAVED_REPORT_VIEW'),
    ('MANAGER','SAVED_REPORT_CREATE'),('MANAGER','ANNOUNCEMENT_CREATE'),('MANAGER','TEAM_VIEW'),
    -- Sales Executive
    ('SALES_EXECUTIVE','LEAD_VIEW'),('SALES_EXECUTIVE','LEAD_CREATE'),('SALES_EXECUTIVE','LEAD_EDIT'),
    ('SALES_EXECUTIVE','CUSTOMER_VIEW'),('SALES_EXECUTIVE','CUSTOMER_CREATE'),('SALES_EXECUTIVE','CUSTOMER_EDIT'),
    ('SALES_EXECUTIVE','DEAL_VIEW'),('SALES_EXECUTIVE','DEAL_CREATE'),('SALES_EXECUTIVE','DEAL_EDIT'),
    ('SALES_EXECUTIVE','DEAL_CHANGE_STAGE'),('SALES_EXECUTIVE','PIPELINE_VIEW'),
    ('SALES_EXECUTIVE','PRODUCT_VIEW'),('SALES_EXECUTIVE','QUOTATION_VIEW'),
    ('SALES_EXECUTIVE','QUOTATION_CREATE'),('SALES_EXECUTIVE','QUOTATION_EDIT'),
    ('SALES_EXECUTIVE','VISIT_VIEW'),('SALES_EXECUTIVE','VISIT_CREATE'),('SALES_EXECUTIVE','VISIT_EDIT'),
    ('SALES_EXECUTIVE','MEETING_VIEW'),('SALES_EXECUTIVE','MEETING_CREATE'),('SALES_EXECUTIVE','MEETING_EDIT'),
    ('SALES_EXECUTIVE','TARGET_VIEW'),('SALES_EXECUTIVE','CALL_VIEW'),('SALES_EXECUTIVE','CALL_CREATE'),
    ('SALES_EXECUTIVE','FOLLOW_UP_VIEW'),('SALES_EXECUTIVE','FOLLOW_UP_CREATE'),
    -- HR
    ('HR','EMPLOYEE_VIEW'),('HR','EMPLOYEE_CREATE'),('HR','EMPLOYEE_EDIT'),('HR','EMPLOYEE_DELETE'),
    ('HR','EMPLOYEE_EXPORT'),('HR','ATTENDANCE_CREATE'),('HR','ATTENDANCE_EDIT'),('HR','ATTENDANCE_APPROVE'),
    ('HR','ATTENDANCE_EXPORT'),('HR','SHIFT_VIEW'),('HR','SHIFT_CREATE'),('HR','SHIFT_EDIT'),('HR','SHIFT_DELETE'),
    ('HR','LEAVE_EDIT'),('HR','LEAVE_APPROVE'),('HR','LEAVE_EXPORT'),
    ('HR','HOLIDAY_VIEW'),('HR','HOLIDAY_CREATE'),('HR','HOLIDAY_EDIT'),('HR','HOLIDAY_DELETE'),
    ('HR','SALARY_VIEW'),('HR','SALARY_CREATE'),('HR','SALARY_EDIT'),
    ('HR','PAYSLIP_CREATE'),('HR','PAYSLIP_GENERATE'),('HR','PAYSLIP_EXPORT'),
    ('HR','USER_VIEW'),('HR','USER_CREATE'),('HR','USER_EDIT'),
    ('HR','ASSET_CREATE'),('HR','ASSET_EDIT'),('HR','ASSET_ASSIGN'),('HR','ASSET_EXPORT'),
    ('HR','ANNOUNCEMENT_CREATE'),('HR','ANNOUNCEMENT_EDIT'),('HR','ANNOUNCEMENT_DELETE'),
    ('HR','POLICY_CREATE'),('HR','POLICY_EDIT'),('HR','POLICY_TRACK'),
    ('HR','DSR_REVIEW'),('HR','REPORT_VIEW'),('HR','REPORT_EXPORT'),('HR','MIS_VIEW'),
    ('HR','BRANCH_VIEW'),('HR','DEPARTMENT_VIEW'),('HR','DESIGNATION_VIEW'),('HR','TEAM_VIEW'),
    -- Pharmacist
    ('PHARMACIST','PRESCRIPTION_VIEW'),('PHARMACIST','PRESCRIPTION_CREATE'),('PHARMACIST','PRESCRIPTION_EDIT'),
    ('PHARMACIST','PRESCRIPTION_VERIFY'),('PHARMACIST','PRESCRIPTION_UPLOAD'),('PHARMACIST','PRESCRIPTION_EXPORT'),
    ('PHARMACIST','PATIENT_VIEW'),('PHARMACIST','PATIENT_EDIT'),('PHARMACIST','PATIENT_HEALTH_VIEW'),
    ('PHARMACIST','DOCTOR_VIEW'),('PHARMACIST','DOCTOR_CREATE'),('PHARMACIST','DOCTOR_EDIT'),
    ('PHARMACIST','MEDICINE_VIEW'),('PHARMACIST','MEDICINE_CREATE'),('PHARMACIST','MEDICINE_EDIT'),
    ('PHARMACIST','INVENTORY_VIEW'),('PHARMACIST','INVENTORY_EXPORT'),
    ('PHARMACIST','ORDER_VIEW'),('PHARMACIST','ORDER_STATUS_CHANGE'),('PHARMACIST','INVOICE_VIEW'),
    ('PHARMACIST','INVOICE_GENERATE'),('PHARMACIST','DRUG_REGISTER_VIEW'),('PHARMACIST','DRUG_REGISTER_CREATE'),
    ('PHARMACIST','DRUG_REGISTER_EXPORT'),('PHARMACIST','ADVERSE_EVENT_VIEW'),('PHARMACIST','ADVERSE_EVENT_CREATE'),
    ('PHARMACIST','LICENSE_VIEW'),('PHARMACIST','REPORT_VIEW'),('PHARMACIST','MIS_VIEW'),
    ('PHARMACIST','TICKET_VIEW'),('PHARMACIST','TICKET_CREATE'),
    -- Inventory Manager
    ('INVENTORY_MANAGER','MEDICINE_VIEW'),('INVENTORY_MANAGER','MEDICINE_CREATE'),('INVENTORY_MANAGER','MEDICINE_EDIT'),
    ('INVENTORY_MANAGER','MEDICINE_DELETE'),('INVENTORY_MANAGER','MEDICINE_EXPORT'),
    ('INVENTORY_MANAGER','INVENTORY_VIEW'),('INVENTORY_MANAGER','INVENTORY_CREATE'),('INVENTORY_MANAGER','INVENTORY_EDIT'),
    ('INVENTORY_MANAGER','INVENTORY_EXPORT'),('INVENTORY_MANAGER','INVENTORY_ADJUST'),('INVENTORY_MANAGER','INVENTORY_RECALL'),
    ('INVENTORY_MANAGER','SUPPLIER_VIEW'),('INVENTORY_MANAGER','SUPPLIER_CREATE'),('INVENTORY_MANAGER','SUPPLIER_EDIT'),
    ('INVENTORY_MANAGER','PURCHASE_ORDER_VIEW'),('INVENTORY_MANAGER','PURCHASE_ORDER_CREATE'),
    ('INVENTORY_MANAGER','PURCHASE_ORDER_EDIT'),('INVENTORY_MANAGER','PURCHASE_ORDER_APPROVE'),
    ('INVENTORY_MANAGER','GRN_VIEW'),('INVENTORY_MANAGER','GRN_CREATE'),('INVENTORY_MANAGER','GRN_POST'),
    ('INVENTORY_MANAGER','ORDER_VIEW'),('INVENTORY_MANAGER','REPORT_VIEW'),('INVENTORY_MANAGER','REPORT_EXPORT'),
    ('INVENTORY_MANAGER','MIS_VIEW'),('INVENTORY_MANAGER','RETURN_VIEW'),('INVENTORY_MANAGER','RETURN_EDIT'),
    -- Billing / Accounts
    ('BILLING','ORDER_VIEW'),('BILLING','ORDER_EXPORT'),('BILLING','INVOICE_VIEW'),('BILLING','INVOICE_CREATE'),
    ('BILLING','INVOICE_GENERATE'),('BILLING','INVOICE_CANCEL'),('BILLING','INVOICE_EXPORT'),
    ('BILLING','PAYMENT_VIEW'),('BILLING','PAYMENT_CREATE'),('BILLING','PAYMENT_EDIT'),('BILLING','PAYMENT_EXPORT'),
    ('BILLING','REFUND_VIEW'),('BILLING','REFUND_CREATE'),('BILLING','REFUND_APPROVE'),
    ('BILLING','COUPON_VIEW'),('BILLING','COUPON_CREATE'),('BILLING','COUPON_EDIT'),
    ('BILLING','PATIENT_VIEW'),('BILLING','CUSTOMER_VIEW'),('BILLING','REPORT_VIEW'),
    ('BILLING','REPORT_EXPORT'),('BILLING','MIS_VIEW'),('BILLING','SAVED_REPORT_VIEW'),('BILLING','SAVED_REPORT_CREATE'),
    -- Delivery Coordinator
    ('DELIVERY_COORDINATOR','ORDER_VIEW'),('DELIVERY_COORDINATOR','ORDER_STATUS_CHANGE'),
    ('DELIVERY_COORDINATOR','SHIPMENT_VIEW'),('DELIVERY_COORDINATOR','SHIPMENT_CREATE'),
    ('DELIVERY_COORDINATOR','SHIPMENT_EDIT'),('DELIVERY_COORDINATOR','SHIPMENT_STATUS_CHANGE'),
    ('DELIVERY_COORDINATOR','SHIPMENT_EXPORT'),('DELIVERY_COORDINATOR','DELIVERY_AGENT_VIEW'),
    ('DELIVERY_COORDINATOR','DELIVERY_AGENT_CREATE'),('DELIVERY_COORDINATOR','DELIVERY_AGENT_EDIT'),
    ('DELIVERY_COORDINATOR','RETURN_VIEW'),('DELIVERY_COORDINATOR','RETURN_CREATE'),('DELIVERY_COORDINATOR','RETURN_EDIT'),
    ('DELIVERY_COORDINATOR','PAYMENT_VIEW'),('DELIVERY_COORDINATOR','PAYMENT_CREATE'),
    ('DELIVERY_COORDINATOR','PATIENT_VIEW'),('DELIVERY_COORDINATOR','REPORT_VIEW'),('DELIVERY_COORDINATOR','MIS_VIEW'),
    -- Doctor
    ('DOCTOR','APPOINTMENT_VIEW'),('DOCTOR','APPOINTMENT_CREATE'),('DOCTOR','APPOINTMENT_EDIT'),
    ('DOCTOR','CONSULTATION_VIEW'),('DOCTOR','CONSULTATION_CREATE'),('DOCTOR','CONSULTATION_EDIT'),
    ('DOCTOR','PATIENT_VIEW'),('DOCTOR','PATIENT_HEALTH_VIEW'),
    ('DOCTOR','PRESCRIPTION_VIEW'),('DOCTOR','PRESCRIPTION_CREATE'),('DOCTOR','PRESCRIPTION_EDIT'),
    ('DOCTOR','MEDICINE_VIEW'),('DOCTOR','DOCTOR_VIEW');

INSERT INTO role_permissions (tenant_id, role_id, permission_id)
SELECT DISTINCT r.tenant_id, r.id, p.id
FROM tmp_role_perm trp
JOIN roles r       ON r.code = trp.role_code
JOIN permissions p ON p.code = trp.perm_pattern
ON CONFLICT (role_id, permission_id) DO NOTHING;
