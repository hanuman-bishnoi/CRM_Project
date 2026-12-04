import { Activity, Archive, BriefcaseBusiness, Building2, CalendarDays, ChartNoAxesCombined, ClipboardList, ContactRound, Headset, LayoutDashboard, Megaphone, MessageSquare, Package, Pill, ReceiptText, Settings, ShieldCheck, Truck, UsersRound, Video } from 'lucide-react';

export type Field = { key: string; label: string; type?: 'number' | 'date' | 'datetime' | 'text' | 'long' | 'select'; options?: string[]; lookup?: string; required?: boolean };
export type Screen = {
  id?: string; slug: string; title: string; permission: string; endpoint: string;
  columns: [key: string, label: string][]; params?: Record<string, unknown>;
  create?: Field[]; actions?: { label: string; path: (row: Record<string, unknown>) => string; permission: string; method?: 'patch' | 'post'; body?: object }[];
  exportPath?: string; searchParam?: string;
};

const fields = (...items: [string, string][]): [string, string][] => items;
const entry = (slug: string, title: string, permission: string, endpoint: string, columns: Screen['columns'], extra: Partial<Screen> = {}): Screen =>
  ({ slug, title, permission, endpoint, columns, ...extra });
const name = { key: 'name', label: 'Name', required: true } as const;
const phone = { key: 'phone', label: 'Phone', required: true } as const;

export const groups = [
  { title: 'Sales workspace', icon: ContactRound, screens: [
    entry('leads','Leads','LEAD_VIEW','/leads',fields(['name','Lead'],['phone','Phone'],['sourceName','Source'],['statusName','Status'],['assignedToName','Assigned to'],['nextFollowUpAt','Next follow-up']), {
      id:'LD-01', searchParam:'query', exportPath:'/leads/export',
      create:[name,phone,{key:'email',label:'Email'},{key:'sourceId',label:'Source',lookup:'/lead-settings/sources',required:true},{key:'city',label:'City'},{key:'requirement',label:'Requirement',type:'long'},{key:'budget',label:'Budget',type:'number'}],
    }),
    entry('customers','Customers','CUSTOMER_VIEW','/customers',fields(['name','Customer'],['phone','Phone'],['email','Email'],['city','City'],['status','Status']),{id:'SL-01',searchParam:'query'}),
    entry('deals','Deals','DEAL_VIEW','/deals',fields(['title','Deal'],['stageName','Stage'],['value','Value'],['probability','Probability'],['expectedCloseDate','Expected close']),{id:'SL-07'}),
    entry('quotations','Quotations','QUOTATION_VIEW','/quotations',fields(['quotationNo','Quotation'],['customerName','Customer'],['total','Total'],['status','Status'],['validUntil','Valid until']),{id:'SL-12'}),
    entry('visits','Field visits','VISIT_VIEW','/visits',fields(['customerName','Customer'],['purpose','Purpose'],['checkInAt','Checked in'],['checkOutAt','Checked out'],['status','Status']),{id:'SL-15'}),
    entry('meetings','Meetings','MEETING_VIEW','/meetings',fields(['title','Meeting'],['startsAt','Starts'],['status','Status'],['location','Location']),{id:'SL-18'}),
    entry('targets','Sales targets','TARGET_VIEW','/targets',fields(['name','Target'],['targetValue','Target value'],['achievedValue','Achieved value'],['periodStart','Start'],['periodEnd','End']),{id:'SL-19'}),
  ] },
  { title: 'Telecaller', icon: Headset, screens: [
    entry('my-day','My day','LEAD_VIEW','/leads/call-queue',fields(['name','Lead'],['phone','Phone'],['statusName','Status'],['nextFollowUpAt','Next follow-up']),{id:'TC-01'}),
    entry('calls','Call history','CALL_VIEW','/calls',fields(['leadName','Lead'],['toNumber','Phone'],['startedAt','Started'],['durationSec','Seconds'],['status','Outcome'],['dispositionName','Disposition']),{id:'TC-04'}),
    entry('callbacks','Follow-ups','FOLLOW_UP_VIEW','/follow-ups/today',fields(['leadName','Lead'],['scheduledAt','Scheduled'],['status','Status'],['purpose','Purpose']),{id:'TC-07',actions:[{label:'Complete',path:r=>'/follow-ups/'+r.id+'/complete',permission:'FOLLOW_UP_EDIT',body:{}}]}),
    entry('campaigns','Campaigns','CAMPAIGN_VIEW','/campaigns',fields(['name','Campaign'],['status','Status'],['totalLeads','Leads'],['calledLeads','Called'],['connectedLeads','Connected']),{id:'TC-11',create:[name,{key:'description',label:'Description',type:'long'},{key:'targetCalls',label:'Target calls',type:'number'},{key:'startDate',label:'Starts',type:'date'},{key:'endDate',label:'Ends',type:'date'}]}),
    entry('call-scripts','Call scripts','CALL_SCRIPT_VIEW','/telecaller/scripts',fields(['title','Script'],['category','Category'],['versionNo','Version'],['active','Active']),{id:'TC-09'}),
    entry('templates','Message templates','TEMPLATE_VIEW','/templates',fields(['name','Template'],['channel','Channel'],['category','Category'],['active','Active'])),
    entry('messages','Message log','MESSAGE_VIEW','/messages',fields(['recipientPhone','Recipient'],['channel','Channel'],['sentAt','Sent'],['status','Status'])),
  ] },
  { title: 'Pharmacy', icon: Pill, screens: [
    entry('patients','Patients','PATIENT_VIEW','/patients',fields(['patientCode','Patient ID'],['name','Patient'],['phone','Phone'],['status','Status'],['chronic','Chronic']),{searchParam:'query',create:[name,phone,{key:'email',label:'Email'}]}),
    entry('prescriptions','Prescription review','PRESCRIPTION_VERIFY','/prescriptions/queue',fields(['prescriptionNo','Prescription'],['patientName','Patient'],['itemCount','Medicine lines'],['status','Status'],['uploadedAt','Received'])),
    entry('medicines','Medicines','MEDICINE_VIEW','/medicines',fields(['sku','SKU'],['brandName','Medicine'],['strength','Strength'],['form','Form'],['scheduleType','Schedule'],['mrp','MRP']),{searchParam:'query'}),
    entry('stock','Stock summary','INVENTORY_VIEW','/inventory/summary',fields(['brandName','Medicine'],['sku','SKU'],['totalAvailable','Available'],['totalReserved','Reserved'],['stockValue','Stock value']),{exportPath:'/inventory/summary/export'}),
    entry('purchases','Purchase orders','PURCHASE_ORDER_VIEW','/purchase-orders',fields(['poNumber','Purchase order'],['supplierName','Supplier'],['orderDate','Date'],['status','Status'],['grandTotal','Total'])),
    entry('receipts','Goods receipts','GRN_VIEW','/inventory/receipts',fields(['grnNumber','Receipt'],['supplierName','Supplier'],['receivedOn','Received'],['status','Status'])),
    entry('refills','Refill reminders','REFILL_VIEW','/refills/due',fields(['patientName','Patient'],['medicineName','Medicine'],['nextRefillDate','Due date'],['status','Status'])),
    entry('appointments','Appointments','APPOINTMENT_VIEW','/teleconsultations',fields(['appointmentNo','Appointment'],['patientName','Patient'],['doctorName','Doctor'],['scheduledAt','Starts'],['status','Status'])),
  ] },
  { title: 'Orders & support', icon: Truck, screens: [
    entry('orders','Orders','ORDER_VIEW','/orders',fields(['orderNo','Order'],['patientName','Patient'],['status','Status'],['paymentStatus','Payment'],['total','Total'],['createdAt','Created']),{searchParam:'query'}),
    entry('shipments','Shipments','SHIPMENT_VIEW','/shipments',fields(['shipmentNo','Shipment'],['orderNo','Order'],['courierName','Courier'],['trackingNumber','Tracking number'],['status','Status'])),
    entry('returns','Returns','RETURN_VIEW','/returns',fields(['returnNo','Return'],['orderNo','Order'],['reason','Reason'],['status','Status'])),
    entry('support','Support tickets','TICKET_VIEW','/support/tickets',fields(['ticketNo','Ticket'],['subject','Subject'],['priority','Priority'],['status','Status'],['slaDueAt','SLA due'])),
    entry('register','Controlled drug register','DRUG_REGISTER_VIEW','/support/drug-register',fields(['serialNo','Entry'],['patientName','Patient'],['medicineName','Medicine'],['batchNo','Batch'],['quantity','Quantity'])),
  ] },
  { title: 'People & tasks', icon: UsersRound, screens: [
    entry('employees','Employee directory','EMPLOYEE_VIEW','/employees',fields(['employeeCode','Employee ID'],['firstName','First name'],['lastName','Last name'],['designationName','Designation'],['status','Status']),{id:'HR-01'}),
    entry('attendance','My attendance','ATTENDANCE_VIEW','/attendance/my',fields(['attendanceDate','Date'],['clockInAt','Clock in'],['clockOutAt','Clock out'],['workMinutes','Minutes'],['status','Status']),{id:'HR-07'}),
    entry('leave','My leave','LEAVE_VIEW','/leaves/my',fields(['leaveTypeName','Leave type'],['fromDate','From'],['toDate','To'],['days','Days'],['status','Status']),{id:'HR-15'}),
    entry('leave-approvals','Leave approvals','LEAVE_APPROVE','/leaves/approvals',fields(['employeeName','Employee'],['leaveTypeName','Leave type'],['fromDate','From'],['toDate','To'],['days','Days'],['status','Status']),{id:'HR-16'}),
    entry('tasks','Tasks','TASK_VIEW','/tasks',fields(['title','Task'],['assignedToName','Assigned to'],['priority','Priority'],['status','Status'],['dueAt','Due']),{id:'TK-01',searchParam:'query',create:[{key:'title',label:'Title',required:true},{key:'description',label:'Description',type:'long'},{key:'assignedTo',label:'Assignee',lookup:'/users/assignable'},{key:'priority',label:'Priority',type:'select',options:['LOW','MEDIUM','HIGH','URGENT']},{key:'dueAt',label:'Due date',type:'datetime'}]}),
    entry('daily-reports','Daily reports','DSR_VIEW','/dsr/my',fields(['reportDate','Date'],['tasksCompleted','Tasks completed'],['callsMade','Calls made'],['status','Status'])),
  ] },
  { title: 'Workplace', icon: Megaphone, screens: [
    entry('announcements','Announcements','ANNOUNCEMENT_VIEW','/announcements',fields(['title','Announcement'],['category','Category'],['publishedAt','Published'],['readAt','Read']),{actions:[{label:'Mark read',path:r=>'/announcements/'+r.id+'/read',permission:'ANNOUNCEMENT_VIEW',method:'post'}]}),
    entry('policies','Policies','POLICY_VIEW','/policies',fields(['title','Policy'],['version','Version'],['category','Category'],['publishedAt','Published'],['acknowledgedAt','Acknowledged']),{actions:[{label:'Acknowledge',path:r=>'/policies/'+r.id+'/acknowledge',permission:'POLICY_ACKNOWLEDGE',method:'post',body:{}}]}),
    entry('assets','My assets','ASSET_VIEW','/assets/mine',fields(['assetTag','Asset tag'],['name','Asset'],['condition','Condition'],['assignedOn','Assigned'])),
    entry('celebrations','Celebrations','CELEBRATION_VIEW','/celebrations',fields(['name','Employee'],['type','Celebration'],['day','Day'])),
    entry('chat','Chat rooms','CHAT_VIEW','/chat/rooms',fields(['name','Room'],['roomType','Type'],['lastMessagePreview','Last message'],['unreadCount','Unread'])),
    entry('video-history','Internal call history','RTC_CALL_HISTORY','/rtc/calls',fields(['callType','Type'],['status','Status'],['startedAt','Started'],['durationSec','Seconds'])),
  ] },
  { title: 'Administration', icon: Settings, screens: [
    entry('users','Users','USER_VIEW','/users',fields(['name','User'],['email','Email'],['roleName','Role'],['status','Status']),{id:'AC-01',searchParam:'query'}),
    entry('roles','Roles','ROLE_VIEW','/roles',fields(['name','Role'],['code','Code'],['dataScope','Access scope'],['userCount','Users']),{id:'AC-04'}),
    entry('branches','Branches','BRANCH_VIEW','/branches',fields(['name','Branch'],['code','Code'],['city','City'],['active','Active']),{id:'AC-08'}),
    entry('departments','Departments','DEPARTMENT_VIEW','/departments',fields(['name','Department'],['code','Code'],['active','Active']),{id:'AC-09'}),
    entry('designations','Designations','DESIGNATION_VIEW','/designations',fields(['name','Designation'],['code','Code'],['active','Active']),{id:'AC-10'}),
    entry('teams','Teams','TEAM_VIEW','/teams',fields(['name','Team'],['branchName','Branch'],['leaderName','Team leader'],['memberCount','Members']),{id:'AC-11'}),
    entry('settings','System settings','SETTING_VIEW','/system/settings',fields(['label','Setting'],['category','Category'],['settingKey','Key'],['settingValue','Value'])),
  ] },
];

export const screens = groups.flatMap((group) => group.screens);
export const navigationIcons = { dashboard: LayoutDashboard, reports: ChartNoAxesCombined, notifications: Megaphone, profiles: ContactRound, calls: Headset, calendar: CalendarDays, tasks: ClipboardList, orders: ReceiptText, sales: BriefcaseBusiness, chat: MessageSquare, assets: Archive, compliance: ShieldCheck, inventory: Package, appointments: Video, organization: Building2, activity: Activity };
