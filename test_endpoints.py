import urllib.request
import urllib.error
import json
import ssl
import re

# 1. Fetch OpenAPI Spec
req = urllib.request.urlopen('http://localhost:8080/v3/api-docs')
spec = json.loads(req.read().decode('utf-8'))
spec_paths = set(spec.get('paths', {}).keys())

def api_call(path, method="GET", token=None, body=None):
    url = f"http://localhost:8080{path}"
    headers = {}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode('utf-8')
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req) as resp:
            content = resp.read().decode('utf-8')
            return resp.status, json.loads(content) if content else {}
    except urllib.error.HTTPError as e:
        err_body = e.read().decode('utf-8')
        return e.code, err_body
    except Exception as e:
        return 0, str(e)

# Logins
_, admin_login = api_call('/api/v1/auth/login', 'POST', body={'email': 'admin@apartmentledger.com', 'password': 'Admin@123'})
admin_token = admin_login['accessToken']
admin_society_id = admin_login['societyId']

_, resident_login = api_call('/api/v1/auth/login', 'POST', body={'email': 'resident@apartmentledger.com', 'password': 'Resident@123'})
resident_token = resident_login['accessToken']
# extract flat_id from jwt
import base64
payload = json.loads(base64.b64decode(resident_token.split('.')[1] + '==').decode('utf-8'))
resident_flat_id = payload.get('flat_id')

# Ensure at least one discussion exists
_, discussions = api_call('/api/v1/community/discussions', 'GET', admin_token)
if not discussions or not isinstance(discussions, list) or len(discussions) == 0:
    _, new_disc = api_call('/api/v1/community/discussions', 'POST', admin_token, {
        "title": "Community General Discussion",
        "content": "Welcome everyone to our society portal discussion board."
    })
    disc_id = new_disc['id']
else:
    disc_id = discussions[0]['id']

_, categories = api_call('/api/v1/admin/accounting/expenses/categories', 'GET', admin_token)
cat_id = categories[0]['id'] if (isinstance(categories, list) and len(categories) > 0) else '00000000-0000-0000-0000-000000000000'

_, bills = api_call('/api/v1/admin/accounting/bills', 'GET', admin_token)
bill_id = bills[0]['id'] if (isinstance(bills, list) and len(bills) > 0) else None

# List of 25 frontend paths from grep hits before
grep_25 = [
    ("AccountingReports.tsx:28", "/api/reports/defaulters?societyId=${societyId}", f"/api/v1/admin/accounting/reports/defaulters?societyId={admin_society_id}", "GET", admin_token, None),
    ("AccountingReports.tsx:41", "/api/reports/collections?societyId=${societyId}", f"/api/v1/admin/accounting/reports/collections?societyId={admin_society_id}", "GET", admin_token, None),
    ("AdminAuditLog.tsx:24", "/api/audit/society/${societyId}", f"/api/v1/admin/audit/{admin_society_id}", "GET", admin_token, None),
    ("AdminCommunity.tsx:24", "/api/community/notices", "/api/v1/community/notices", "GET", admin_token, None),
    ("AdminCommunity.tsx:32", "/api/community/discussions", "/api/v1/community/discussions", "GET", admin_token, None),
    ("AdminCommunity.tsx:40", "/api/community/meetings", "/api/v1/community/meetings", "GET", admin_token, None),
    ("AdminCommunity.tsx:47", "/api/community/admin/discussions/${id}/pin", f"/api/v1/community/admin/discussions/{disc_id}/pin", "POST", admin_token, None),
    ("AdminCommunity.tsx:55", "/api/community/admin/discussions/${id}/close", f"/api/v1/community/admin/discussions/{disc_id}/close", "POST", admin_token, None),
    ("AdminDashboard.tsx:23", "/api/dashboard/admin", "/api/v1/dashboard/admin", "GET", admin_token, None),
    ("AdminSettings.tsx:24", "/api/societies/${societyId}/settings", f"/api/v1/admin/settings/billing/{admin_society_id}", "GET", admin_token, None),
    ("AdminSettings.tsx:37", "/api/societies/${societyId}/settings", f"/api/v1/admin/settings/billing/{admin_society_id}", "POST", admin_token, {
        "societyId": admin_society_id,
        "defaultMaintenancePaise": 500000,
        "dueDayOfMonth": 5,
        "lateFeeType": "FLAT",
        "lateFeeValuePaise": 20000
    }),
    ("Expenses.tsx:27", "/api/admin/accounting/expenses", "/api/v1/admin/accounting/expenses", "GET", admin_token, None),
    ("Expenses.tsx:36", "/api/admin/accounting/expenses/categories", "/api/v1/admin/accounting/expenses/categories", "GET", admin_token, None),
    ("Expenses.tsx:45", "/api/admin/accounting/expenses", "/api/v1/admin/accounting/expenses", "POST", admin_token, {
        "societyId": admin_society_id,
        "categoryId": cat_id,
        "amountPaise": 150000,
        "expenseDate": "2026-11-16",
        "vendor": "General Hardware",
        "description": "Maintenance supplies"
    }),
    ("GenerateBills.tsx:30", "/api/admin/accounting/bills/generate", "/api/v1/admin/accounting/bills/generate", "POST", admin_token, {
        "societyId": admin_society_id,
        "billingMonth": "2026-11-01",
        "description": "Monthly Maintenance"
    }),
    ("ManageBills.tsx:24", "/api/admin/accounting/bills", "/api/v1/admin/accounting/bills", "GET", admin_token, None),
    ("RecordPayment.tsx:31", "/api/admin/accounting/bills/flat/${flatId}/unpaid", f"/api/v1/resident/accounting/bills/flat/{resident_flat_id}", "GET", resident_token, None),
    ("RecordPayment.tsx:44", "/api/admin/accounting/payments/record", "/api/v1/admin/accounting/payments/offline", "POST", admin_token, {
        "societyId": admin_society_id,
        "billId": bill_id if bill_id else "00000000-0000-0000-0000-000000000000",
        "amountPaise": 500000,
        "paymentMethod": "CASH",
        "paymentDate": "2026-11-16",
        "referenceId": "OFFLINE-001",
        "notes": "Cash payment recorded by admin"
    }),
    ("SocietyLedger.tsx:26", "/api/admin/accounting/ledger/trial-balance", "/api/v1/admin/accounting/ledger/trial-balance", "GET", admin_token, None),
    ("MyDues.tsx:27", "/api/resident/accounting/dues", f"/api/v1/resident/accounting/bills/flat/{resident_flat_id}", "GET", resident_token, None),
    ("MyDues.tsx:40", "/api/resident/accounting/bills/${billId}/pay", "/api/v1/resident/accounting/payments/create-order", "POST", resident_token, {
        "billId": bill_id if bill_id else "00000000-0000-0000-0000-000000000000",
        "amount": 500000
    }),
    ("ResidentCommunity.tsx:25", "/api/community/notices", "/api/v1/community/notices", "GET", resident_token, None),
    ("ResidentCommunity.tsx:33", "/api/community/discussions", "/api/v1/community/discussions", "GET", resident_token, None),
    ("ResidentCommunity.tsx:41", "/api/community/meetings", "/api/v1/community/meetings", "GET", resident_token, None),
    ("ResidentDashboard.tsx:24", "/api/dashboard/resident", "/api/v1/dashboard/resident", "GET", resident_token, None)
]

def match_spec(path):
    path_clean = path.split('?')[0]
    for sp in spec_paths:
        regex = '^' + re.sub(r'\{[^}]+\}', '[^/]+', sp) + '$'
        if re.match(regex, path_clean):
            return sp
    return None

print("| Frontend Path | Exists in Spec (Y/N) | Matched Spec Template | HTTP Status (Valid Token) | Was Already Broken Pre-/v1? | Fix Applied |")
print("|---|---|---|---|---|---|")

for src, orig_path, req_path, method, token, body in grep_25:
    matched = match_spec(req_path)
    exists = "Y" if matched else "N"
    
    status, res = api_call(req_path, method, token, body)
    
    # Check if broken before
    broken_pre_v1 = "No"
    fix_applied = "Updated to /api/v1"
    if "reports/defaulters" in orig_path or "reports/collections" in orig_path:
        broken_pre_v1 = "Yes (Frontend called `/api/reports/*`, but backend was `/api/admin/accounting/reports/*`)"
        fix_applied = "Aligned to `/api/v1/admin/accounting/reports/*`"
    elif "audit/society" in orig_path:
        broken_pre_v1 = "Yes (Controller path was `/api/admin/audit` after commit 15a4c8c; frontend called `/api/audit/society/{societyId}`)"
        fix_applied = "Mapped `/{societyId}` in AuditLogController, validated tenant"
    elif "societies/${societyId}/settings" in orig_path:
        broken_pre_v1 = "Yes (Controller was moved to `/admin/settings/billing` without `{societyId}` in commit 15a4c8c; frontend called `/api/societies/{societyId}/settings`)"
        fix_applied = "Mapped `/billing/{societyId}` in AdminSettingsController, validated tenant"
    elif "bills/flat/${flatId}/unpaid" in orig_path:
        broken_pre_v1 = "Yes (Endpoint was `/api/resident/accounting/bills/flat`)"
        fix_applied = "Aligned to `/api/v1/resident/accounting/bills/flat/{flatId}`"
    elif "payments/record" in orig_path:
        broken_pre_v1 = "Yes (Backend endpoint was `/api/admin/accounting/payments/offline`)"
        fix_applied = "Aligned to `/api/v1/admin/accounting/payments/offline`"
    elif "resident/accounting/dues" in orig_path:
        broken_pre_v1 = "Yes (Backend endpoint was `/api/resident/accounting/bills/flat`)"
        fix_applied = "Aligned to `/api/v1/resident/accounting/bills/flat`"
    elif "bills/${billId}/pay" in orig_path:
        broken_pre_v1 = "Yes (Backend endpoint was `/api/resident/accounting/payments/create-order`)"
        fix_applied = "Aligned to `/api/v1/resident/accounting/payments/create-order`"

    print(f"| `{orig_path}` | {exists} | `{matched or 'None'}` | {status} | {broken_pre_v1} | {fix_applied} |")
