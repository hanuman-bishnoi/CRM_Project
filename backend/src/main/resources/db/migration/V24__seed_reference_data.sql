-- =====================================================================
-- V24 : Reference / master data for the default tenant
-- =====================================================================

-- ------------------------- Branch -------------------------
INSERT INTO branches (tenant_id, code, name, city, state, state_code, pincode, is_active)
SELECT id, 'HO', 'Head Office', 'Pune', 'Maharashtra', '27', '411001', true FROM tenants WHERE code = 'default';

-- ------------------------- Departments / designations -------------------------
INSERT INTO departments (tenant_id, name, code)
SELECT t.id, d.name, d.code
FROM tenants t CROSS JOIN (VALUES
    ('Sales','SALES'), ('Telecalling','TELE'), ('Pharmacy','PHARM'),
    ('Inventory','INV'), ('Accounts','ACC'), ('Delivery','DEL'),
    ('Human Resources','HR'), ('Support','SUP')
) AS d(name, code)
WHERE t.code = 'default';

INSERT INTO designations (tenant_id, name, level_order)
SELECT t.id, d.name, d.lvl
FROM tenants t CROSS JOIN (VALUES
    ('Director',10), ('Branch Manager',20), ('Team Leader',30),
    ('Senior Telecaller',40), ('Telecaller',50), ('Sales Executive',50),
    ('Registered Pharmacist',40), ('Inventory Executive',50),
    ('Accounts Executive',50), ('Delivery Executive',60), ('HR Executive',50)
) AS d(name, lvl)
WHERE t.code = 'default';

-- ------------------------- Teams -------------------------
INSERT INTO teams (tenant_id, name, code, branch_id, team_type, auto_assign_enabled)
SELECT t.id, x.name, x.code, b.id, x.ttype, x.auto
FROM tenants t
JOIN branches b ON b.tenant_id = t.id AND b.code = 'HO'
CROSS JOIN (VALUES
    ('Telecalling Team A','TELE-A','TELECALLER', true),
    ('Telecalling Team B','TELE-B','TELECALLER', true),
    ('Field Sales Team','SALES-1','SALES', false),
    ('Pharmacy Desk','PHARM-1','PHARMACY', false),
    ('Delivery Team','DEL-1','DELIVERY', false)
) AS x(name, code, ttype, auto)
WHERE t.code = 'default';

-- ------------------------- Lead sources & statuses -------------------------
INSERT INTO lead_sources (tenant_id, name, code, channel, sort_order)
SELECT t.id, s.name, s.code, s.channel, s.ord
FROM tenants t CROSS JOIN (VALUES
    ('Manual Entry','MANUAL','MANUAL',10),
    ('Excel / CSV Import','IMPORT','IMPORT',20),
    ('Facebook Ads (CSV)','FB_CSV','IMPORT',30),
    ('Google Ads (CSV)','GOOGLE_CSV','IMPORT',40),
    ('Website Enquiry','WEBSITE','WEBSITE',50),
    ('Inbound Call','INBOUND','INBOUND_CALL',60),
    ('Referral','REFERRAL','REFERRAL',70),
    ('Walk-in','WALK_IN','WALK_IN',80)
) AS s(name, code, channel, ord)
WHERE t.code = 'default';

INSERT INTO lead_statuses (tenant_id, name, code, color, sort_order, stage_type, is_default, is_closed, requires_reason)
SELECT t.id, s.name, s.code, s.color, s.ord, s.stage, s.is_def, s.closed, s.reason
FROM tenants t CROSS JOIN (VALUES
    ('New','NEW','#2563EB',10,'OPEN',true,false,false),
    ('Contacted','CONTACTED','#7C3AED',20,'IN_PROGRESS',false,false,false),
    ('Interested','INTERESTED','#0F766E',30,'IN_PROGRESS',false,false,false),
    ('Follow-up','FOLLOW_UP','#D97706',40,'IN_PROGRESS',false,false,false),
    ('Not Interested','NOT_INTERESTED','#94A3B8',50,'LOST',false,true,true),
    ('Won','WON','#16A34A',60,'WON',false,true,false),
    ('Lost','LOST','#DC2626',70,'LOST',false,true,true)
) AS s(name, code, color, ord, stage, is_def, closed, reason)
WHERE t.code = 'default';

-- ------------------------- Call dispositions -------------------------
INSERT INTO call_dispositions (tenant_id, name, code, outcome_type, requires_follow_up, sort_order, maps_to_status_id)
SELECT t.id, d.name, d.code, d.otype, d.fu, d.ord, ls.id
FROM tenants t
CROSS JOIN (VALUES
    ('Interested','INTERESTED','POSITIVE',true,10,'INTERESTED'),
    ('Not Interested','NOT_INTERESTED','NEGATIVE',false,20,'NOT_INTERESTED'),
    ('Callback Requested','CALLBACK','NEUTRAL',true,30,'FOLLOW_UP'),
    ('Wrong Number','WRONG_NUMBER','INVALID',false,40,NULL),
    ('Order Placed','ORDER_PLACED','POSITIVE',false,50,'WON'),
    ('Price Too High','PRICE_HIGH','NEGATIVE',true,60,'FOLLOW_UP'),
    ('Already Buying Elsewhere','COMPETITOR','NEGATIVE',false,70,'NOT_INTERESTED'),
    ('Language Barrier','LANGUAGE','INVALID',false,80,NULL)
) AS d(name, code, otype, fu, ord, status_code)
LEFT JOIN lead_statuses ls ON ls.tenant_id = t.id AND ls.code = d.status_code
WHERE t.code = 'default';

-- ------------------------- Sales pipeline -------------------------
INSERT INTO pipelines (tenant_id, name, is_default)
SELECT id, 'Default Sales Pipeline', true FROM tenants WHERE code = 'default';

INSERT INTO pipeline_stages (tenant_id, pipeline_id, name, sort_order, probability, stage_type)
SELECT t.id, p.id, s.name, s.ord, s.prob, s.stype
FROM tenants t
JOIN pipelines p ON p.tenant_id = t.id AND p.is_default = true
CROSS JOIN (VALUES
    ('Qualification',10,10,'OPEN'),
    ('Needs Analysis',20,25,'OPEN'),
    ('Quotation Sent',30,50,'OPEN'),
    ('Negotiation',40,75,'OPEN'),
    ('Won',50,100,'WON'),
    ('Lost',60,0,'LOST')
) AS s(name, ord, prob, stype)
WHERE t.code = 'default';

-- ------------------------- HR reference -------------------------
INSERT INTO shifts (tenant_id, name, start_time, end_time, grace_minutes, break_minutes, week_offs)
SELECT t.id, s.name, s.st::time, s.et::time, s.grace, s.brk, s.woff
FROM tenants t CROSS JOIN (VALUES
    ('General (10-7)','10:00','19:00',10,60,'SUNDAY'),
    ('Morning (9-6)','09:00','18:00',10,60,'SUNDAY'),
    ('Evening (2-11)','14:00','23:00',15,60,'SUNDAY')
) AS s(name, st, et, grace, brk, woff)
WHERE t.code = 'default';

INSERT INTO leave_types (tenant_id, name, code, annual_quota, is_paid, carry_forward, max_carry_forward, allow_half_day, requires_document, min_notice_days)
SELECT t.id, l.name, l.code, l.quota, l.paid, l.cf, l.maxcf, l.half, l.doc, l.notice
FROM tenants t CROSS JOIN (VALUES
    ('Casual Leave','CL',12,true,false,0,true,false,1),
    ('Sick Leave','SL',8,true,false,0,true,true,0),
    ('Earned / Privilege Leave','EL',15,true,true,30,true,false,7),
    ('Loss of Pay','LOP',0,false,false,0,true,false,0),
    ('Maternity Leave','ML',182,true,false,0,false,true,30),
    ('Comp Off','CO',0,true,false,0,true,false,1)
) AS l(name, code, quota, paid, cf, maxcf, half, doc, notice)
WHERE t.code = 'default';

-- ------------------------- Warehouse -------------------------
INSERT INTO warehouses (tenant_id, code, name, warehouse_type, branch_id, city, state, is_default, has_cold_chain)
SELECT t.id, 'WH-MAIN', 'Main Store', 'STORE', b.id, 'Pune', 'Maharashtra', true, true
FROM tenants t JOIN branches b ON b.tenant_id = t.id AND b.code = 'HO'
WHERE t.code = 'default';

-- ------------------------- Medicine categories -------------------------
INSERT INTO medicine_categories (tenant_id, name)
SELECT t.id, c.name
FROM tenants t CROSS JOIN (VALUES
    ('Diabetes Care'), ('Cardiac Care'), ('Blood Pressure'), ('Thyroid'),
    ('Antibiotics'), ('Pain Relief'), ('Gastro'), ('Respiratory'),
    ('Vitamins & Supplements'), ('Dermatology'), ('Ophthalmic'),
    ('Devices & Monitors'), ('Baby Care'), ('Ayurvedic')
) AS c(name)
WHERE t.code = 'default';

-- ------------------------- Asset categories -------------------------
INSERT INTO asset_categories (tenant_id, name, code, requires_serial, requires_imei, expected_life_months)
SELECT t.id, a.name, a.code, a.ser, a.imei, a.life
FROM tenants t CROSS JOIN (VALUES
    ('Laptop','LAP',true,false,48),
    ('Desktop','DSK',true,false,60),
    ('Mobile Phone','MOB',true,true,36),
    ('SIM Card','SIM',true,false,NULL),
    ('Headset','HST',false,false,24),
    ('ID Card','IDC',false,false,NULL),
    ('Printer','PRN',true,false,60),
    ('Furniture','FRN',false,false,120)
) AS a(name, code, ser, imei, life)
WHERE t.code = 'default';

-- ------------------------- Message templates -------------------------
INSERT INTO message_templates (tenant_id, name, category, channel, body, variables)
SELECT t.id, m.name, m.cat, 'WHATSAPP_MANUAL', m.body, m.vars::jsonb
FROM tenants t CROSS JOIN (VALUES
    ('Refill Reminder','REFILL_REMINDER',
     'Namaste {{patient_name}}, aapki {{medicine_name}} {{days}} din me khatam ho rahi hai. Order confirm karne ke liye reply kijiye. - {{company_name}}',
     '["patient_name","medicine_name","days","company_name"]'),
    ('Order Confirmed','ORDER_UPDATE',
     'Dhanyawad {{patient_name}}! Aapka order {{order_no}} confirm ho gaya hai. Total: Rs {{total}}. Delivery: {{expected_date}}.',
     '["patient_name","order_no","total","expected_date"]'),
    ('Prescription Needed','GENERAL',
     'Namaste {{patient_name}}, {{medicine_name}} ke liye doctor ka prescription chahiye. Photo bhej dijiye, pharmacist verify karega.',
     '["patient_name","medicine_name"]'),
    ('Payment Pending','PAYMENT_REMINDER',
     'Namaste {{patient_name}}, order {{order_no}} ka Rs {{due_amount}} pending hai. Payment karne ke liye reply kijiye.',
     '["patient_name","order_no","due_amount"]'),
    ('Follow-up Call','FOLLOW_UP',
     'Namaste {{lead_name}}, {{company_name}} se baat kar rahe hain. Aapki enquiry ke bare me baat karni thi. Kab call kar sakte hain?',
     '["lead_name","company_name"]')
) AS m(name, cat, body, vars)
WHERE t.code = 'default';

-- ------------------------- Call script (with compliance note) -------------------------
INSERT INTO call_scripts (tenant_id, title, category, body_html, compliance_note, is_active)
SELECT t.id,
       'Refill Reminder Script',
       'REFILL',
       '<h3>Opening</h3><p>Namaste, main {{agent_name}} {{company_name}} se baat kar raha/rahi hoon. Kya main {{patient_name}} se baat kar raha/rahi hoon?</p><h3>Purpose</h3><p>Aapki {{medicine_name}} ki dawai {{days}} din me khatam hone wali hai. Kya aap refill order karna chahenge?</p><h3>Close</h3><p>Order {{order_no}} confirm ho gaya hai, {{expected_date}} tak delivery ho jayegi. Dhanyawad!</p>',
       'Telecaller medicine suggest nahi karega aur dose advice nahi dega. Dawai ya dose ka sawaal pharmacist ya doctor ko transfer karein. Call recording ki jaankari customer ko dena zaruri hai.',
       true
FROM tenants t WHERE t.code = 'default';

-- ------------------------- System settings -------------------------
INSERT INTO system_settings (tenant_id, setting_key, setting_value, value_type, category, label, is_editable)
SELECT t.id, s.k, s.v, s.vt, s.cat, s.label, true
FROM tenants t CROSS JOIN (VALUES
    ('work.start_time','10:00','TIME','HR','Working hours start'),
    ('work.end_time','19:00','TIME','HR','Working hours end'),
    ('work.week_offs','SUNDAY','STRING','HR','Weekly off days'),
    ('attendance.allow_ip_restriction','false','BOOLEAN','HR','Restrict clock-in to office IPs'),
    ('attendance.require_selfie','false','BOOLEAN','HR','Require selfie on clock-in'),
    ('attendance.geofence_meters','300','NUMBER','HR','Allowed distance from branch (metres)'),
    ('lead.auto_assign','ROUND_ROBIN','STRING','LEAD','Auto-assignment mode'),
    ('lead.duplicate_check','PHONE_EMAIL','STRING','LEAD','Duplicate detection fields'),
    ('lead.stale_after_hours','48','NUMBER','LEAD','Flag a lead stale after N hours of no activity'),
    ('invoice.prefix','INV','STRING','BILLING','Invoice number prefix'),
    ('invoice.terms','Goods once sold will not be taken back unless damaged or expired.','STRING','BILLING','Invoice terms'),
    ('order.prefix','ORD','STRING','BILLING','Order number prefix'),
    ('gst.default_rate','12','NUMBER','BILLING','Default GST rate %'),
    ('gst.place_of_supply_code','27','STRING','BILLING','Home state code for CGST/SGST vs IGST'),
    ('delivery.default_fee','40','NUMBER','BILLING','Default delivery fee'),
    ('delivery.free_above','499','NUMBER','BILLING','Free delivery above order value'),
    ('stock.low_stock_default','10','NUMBER','INVENTORY','Default low-stock threshold'),
    ('stock.near_expiry_days','90','NUMBER','INVENTORY','Near-expiry alert window (days)'),
    ('stock.block_expired_allocation','true','BOOLEAN','INVENTORY','Never allocate expired batches'),
    ('rx.block_schedule_h_without_approval','true','BOOLEAN','COMPLIANCE','Block Rx-only orders without verified prescription'),
    ('rx.validity_days','30','NUMBER','COMPLIANCE','Default prescription validity'),
    ('refill.reminder_lead_days','3','NUMBER','REFILL','Create refill task N days before due'),
    ('recording.retention_days','90','NUMBER','COMPLIANCE','Call recording retention before archive'),
    ('chat.retention_days','365','NUMBER','CHAT','Chat history retention'),
    ('celebration.auto_announcement','true','BOOLEAN','HR','Auto-post birthday and anniversary announcements'),
    ('celebration.hide_birth_year','true','BOOLEAN','HR','Show only date and month, not year'),
    ('ticket.default_sla_hours','24','NUMBER','SUPPORT','Default ticket SLA in hours')
) AS s(k, v, vt, cat, label)
WHERE t.code = 'default';
