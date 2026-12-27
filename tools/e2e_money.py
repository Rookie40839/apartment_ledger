"""
A run through the money flow against a local backend (dev profile, docker-compose database and Redis):
bill, UTR submitted, committee confirms, expense, void, late fee, reports. Usage: python3 tools/e2e_money.py
"""
import base64
import concurrent.futures
import datetime
import json
import subprocess
import sys
import urllib.error
import urllib.request
import uuid

BASE_URL = "http://localhost:8080"


def api_call(path, method="GET", token=None, body=None, extra_headers=None):
    url = f"{BASE_URL}{path}"
    headers = {}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if extra_headers:
        headers.update(extra_headers)
    data = None
    if body is not None:
        if isinstance(body, str):
            data = body.encode("utf-8")
        else:
            headers.setdefault("Content-Type", "application/json")
            data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req) as resp:
            raw = resp.read().decode("utf-8")
            try:
                parsed = json.loads(raw) if raw else {}
            except json.JSONDecodeError:
                parsed = raw
            return resp.status, parsed
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8")
        try:
            parsed = json.loads(raw) if raw else {}
        except json.JSONDecodeError:
            parsed = raw
        return e.code, parsed


def psql_query(sql):
    out = subprocess.check_output(
        ["docker", "exec", "al-postgres", "psql", "-U", "aluser", "-d", "apartmentledger", "-t", "-A", "-c", sql],
        text=True,
    ).strip()
    return out


def decode_jwt(token):
    part = token.split(".")[1]
    part += "=" * (-len(part) % 4)
    return json.loads(base64.b64decode(part).decode("utf-8"))


def main():
    # 1. Admin & Resident login
    status, admin_login = api_call(
        "/api/v1/auth/login",
        "POST",
        body={"email": "admin@apartmentledger.com", "password": "Admin@123"},
    )
    assert status == 200, f"Admin login failed: {status} {admin_login}"
    admin_token = admin_login["accessToken"]
    society_id = admin_login["societyId"]
    print(f"[1] Admin login OK: societyId={society_id}")

    status, res_login = api_call(
        "/api/v1/auth/login",
        "POST",
        body={"email": "resident@apartmentledger.com", "password": "Resident@123"},
    )
    assert status == 200, f"Resident login failed: {status} {res_login}"
    res_token = res_login["accessToken"]
    res_flat_id = decode_jwt(res_token)["flat_id"]
    print(f"    Resident login OK: flatId={res_flat_id}")

    # Without somewhere to pay, no bill can be generated
    status, _ = api_call(
        "/api/v1/admin/settings/payment-details", "PUT", token=admin_token, body={"upiVpa": "society@okaxis", "payeeName": "E2E Society"}
    )
    assert status == 200, f"Saving payment details failed: {status}"

    # Capture baseline balances
    flat_ar_before = int(psql_query(
        f"SELECT COALESCE(SUM(CASE WHEN entry_type='DEBIT' THEN amount_paise ELSE -amount_paise END), 0) "
        f"FROM ledger_entries WHERE flat_id='{res_flat_id}' AND account_type='ACCOUNTS_RECEIVABLE';"
    ))
    status, tb_before = api_call("/api/v1/admin/accounting/ledger/trial-balance", "GET", token=admin_token)
    assert status == 200
    income_before = tb_before["accountBalancesPaise"].get("MAINTENANCE_INCOME", 0)
    bank_before = tb_before["accountBalancesPaise"].get("BANK", 0)

    # 2. Generate bills for a fresh month. The server takes the two months before this one up to the next one.
    this_month = datetime.date.today().replace(day=1)
    used = set(psql_query("SELECT DISTINCT billing_month FROM bills;").splitlines())
    months = [this_month.year * 12 + this_month.month - 1 + d for d in (0, 1, -1, -2)]
    free = [f"{n // 12:04d}-{n % 12 + 1:02d}-01" for n in months if f"{n // 12:04d}-{n % 12 + 1:02d}-01" not in used]
    assert free, "every month that can be billed already has bills: start again with an empty database"
    billing_month = free[0]

    status, gen_resp = api_call(
        "/api/v1/admin/accounting/bills/generate",
        "POST",
        token=admin_token,
        body={
            "societyId": society_id,
            "billingMonth": billing_month,
            "description": f"E2E Maintenance {billing_month}",
            "confirmPastDue": True,
        },
    )
    assert status == 200, f"Generate bills failed: {status} {gen_resp}"
    assert isinstance(gen_resp, dict) and "bills" in gen_resp, f"Expected {{created, skippedExisting, bills}}, got {gen_resp}"
    gen_bills = gen_resp["bills"]
    assert gen_resp["created"] == len(gen_bills) and gen_resp["skippedExisting"] == 0
    assert len(gen_bills) > 0, "No bills generated"
    total_generated = sum(b["totalPaise"] for b in gen_bills)
    print(f"[2] Generated {gen_resp['created']} bills (skipped={gen_resp['skippedExisting']}) for {billing_month}, total={total_generated} paise")

    flat_ar = int(psql_query(
        f"SELECT COALESCE(SUM(CASE WHEN entry_type='DEBIT' THEN amount_paise ELSE -amount_paise END), 0) "
        f"FROM ledger_entries WHERE flat_id='{res_flat_id}' AND account_type='ACCOUNTS_RECEIVABLE';"
    ))
    status, tb_after_bill = api_call("/api/v1/admin/accounting/ledger/trial-balance", "GET", token=admin_token)
    assert status == 200
    income_bal = tb_after_bill["accountBalancesPaise"].get("MAINTENANCE_INCOME", 0)
    res_bill_amount = next(b["totalPaise"] for b in gen_bills if b["flatId"] == res_flat_id)
    assert flat_ar - flat_ar_before == res_bill_amount
    assert income_bal - income_before == -total_generated
    print(f"    Verified: flat AR delta=+{flat_ar - flat_ar_before}, MAINTENANCE_INCOME delta={income_bal - income_before}")

    # 3. Resident GET bills
    status, res_bills = api_call("/api/v1/resident/accounting/bills/flat", "GET", token=res_token)
    assert status == 200
    target_bill = next(b for b in res_bills if b["billingMonth"] == billing_month)
    bill_id = target_bill["id"]
    bill_amount = target_bill["totalPaise"]
    print(f"[3] Resident GET bills OK: billId={bill_id} amountPaise={bill_amount} status={target_bill['status']}")

    # 4. The resident pays and submits the UTR
    today_str = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=5, minutes=30))).date().isoformat()
    utr = uuid.uuid4().hex[:12].upper()

    def submit(amount_paise):
        return api_call(
            "/api/v1/resident/accounting/payments/submit",
            "POST",
            token=res_token,
            body={"billId": bill_id, "amountPaise": amount_paise, "paymentMethod": "UPI", "utr": utr, "paymentDate": today_str},
        )

    status, _ = submit(bill_amount + 1)
    assert status == 400, f"Expected 400 on a submission above the bill, got {status}"
    status, submission = submit(bill_amount)
    assert status == 200 and submission["status"] == "SUBMITTED", f"Submit failed: {status} {submission}"
    payment_id = submission["id"]
    status, _ = submit(bill_amount)
    assert status in (400, 409), f"The same UTR was accepted twice: {status}"
    status, res_bills_waiting = api_call("/api/v1/resident/accounting/bills/flat", "GET", token=res_token)
    assert next(b for b in res_bills_waiting if b["id"] == bill_id)["amountPaidPaise"] == 0, "a submission alone must not pay the bill"
    print(f"[4] UTR {utr} submitted, waiting: paymentId={payment_id}; too much and a repeat are refused")

    # 5. Two concurrent confirms: exactly one applies the money
    def confirm():
        return api_call(f"/api/v1/admin/accounting/payments/{payment_id}/confirm", "POST", token=admin_token, body={})

    status, _ = api_call(f"/api/v1/admin/accounting/payments/{payment_id}/confirm", "POST", token=res_token, body={})
    assert status == 403, f"A resident could confirm their own payment: {status}"
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        results = sorted(f.result()[0] for f in [pool.submit(confirm), pool.submit(confirm)])
    assert results[0] == 200 and results[1] in (400, 409), f"Concurrent confirms: {results}"
    print(f"[5] Concurrent confirms -> HTTP {results[0]} & {results[1]}")

    # 6. Bill PAID, 1 ledger pair, BANK delta, flat outstanding, collection report
    status, res_bills_after = api_call("/api/v1/resident/accounting/bills/flat", "GET", token=res_token)
    assert status == 200
    paid_bill = next(b for b in res_bills_after if b["id"] == bill_id)
    assert paid_bill["status"] == "PAID" and paid_bill["amountPaidPaise"] == bill_amount

    status, all_payments = api_call("/api/v1/admin/accounting/payments", "GET", token=admin_token)
    assert status == 200
    matching_payments = [p for p in all_payments if p.get("referenceId") == utr]
    assert len(matching_payments) == 1, f"Expected 1 payment row, got {len(matching_payments)}"
    payment_id = matching_payments[0]["id"]

    ledger_rows = psql_query(
        f"SELECT id || '|' || account_type || '|' || entry_type || '|' || amount_paise "
        f"FROM ledger_entries WHERE reference_id='{payment_id}' ORDER BY created_at;"
    ).splitlines()
    assert len(ledger_rows) == 2, f"Expected 2 ledger rows, got {len(ledger_rows)}"

    status, tb_after_pay = api_call("/api/v1/admin/accounting/ledger/trial-balance", "GET", token=admin_token)
    assert status == 200
    bank_bal = tb_after_pay["accountBalancesPaise"].get("BANK", 0)
    assert bank_bal - bank_before == bill_amount

    flat_ar_after_pay = int(psql_query(
        f"SELECT COALESCE(SUM(CASE WHEN entry_type='DEBIT' THEN amount_paise ELSE -amount_paise END), 0) "
        f"FROM ledger_entries WHERE flat_id='{res_flat_id}' AND account_type='ACCOUNTS_RECEIVABLE';"
    ))
    assert flat_ar_after_pay == flat_ar_before

    status, coll_report = api_call("/api/v1/admin/accounting/reports/collections", "GET", token=admin_token)
    assert status == 200
    flat_coll = next(c for c in coll_report if c["flatId"] == res_flat_id)
    assert flat_coll["totalCollectedPaise"] >= bill_amount
    print(f"[6] Verified: bill={bill_id} PAID, 1 payment={payment_id}, 1 ledger pair, BANK delta=+{bill_amount}")

    # 7. Overpay rejected on offline payment (400)
    unpaid_bills = [b for b in gen_bills if b["id"] != bill_id]
    overpay_bill = unpaid_bills[0]
    status_over, _ = api_call(
        "/api/v1/admin/accounting/payments/offline",
        "POST",
        token=admin_token,
        body={
            "societyId": society_id,
            "billId": overpay_bill["id"],
            "amountPaise": overpay_bill["totalPaise"] + 1,
            "paymentMethod": "CASH",
            "paymentDate": today_str,
            "referenceId": "OVERPAY-TEST",
        },
    )
    assert status_over == 400, f"Expected 400 on overpay, got {status_over}"
    print(f"[7] Overpay rejected -> HTTP {status_over}")

    # 8. Record an expense of 100000 paise
    status, cats = api_call("/api/v1/admin/accounting/expenses/categories", "GET", token=admin_token)
    assert status == 200 and len(cats) > 0
    status, exp = api_call(
        "/api/v1/admin/accounting/expenses",
        "POST",
        token=admin_token,
        body={
            "societyId": society_id,
            "categoryId": cats[0]["id"],
            "amountPaise": 100000,
            "expenseDate": today_str,
            "vendor": "E2E Vendor",
            "description": "E2E Plumbing",
        },
    )
    assert status == 200
    status, tb_after_exp = api_call("/api/v1/admin/accounting/ledger/trial-balance", "GET", token=admin_token)
    assert status == 200
    bank_after_exp = tb_after_exp["accountBalancesPaise"].get("BANK", 0)
    assert bank_after_exp == bank_bal - 100000
    print(f"[8] Expense 100000 recorded: expenseId={exp['id']}, BANK={bank_after_exp}")

    # 9. Void a bill -> rejected by offline payment (400) & create-order (400) & net AR effect=0
    void_bill_id = unpaid_bills[0]["id"]
    status, _ = api_call(f"/api/v1/admin/accounting/bills/{void_bill_id}/void?reason=E2E+void", "POST", token=admin_token)
    assert status == 200
    status_void_pay, _ = api_call(
        "/api/v1/admin/accounting/payments/offline",
        "POST",
        token=admin_token,
        body={
            "societyId": society_id,
            "billId": void_bill_id,
            "amountPaise": 1000,
            "paymentMethod": "CASH",
            "paymentDate": today_str,
            "referenceId": "VOID-PAY-TEST",
        },
    )
    assert status_void_pay == 400, f"Expected 400 on VOID bill offline payment, got {status_void_pay}"
    void_net = int(psql_query(
        f"SELECT COALESCE(SUM(CASE WHEN entry_type='DEBIT' THEN amount_paise ELSE -amount_paise END), 0) "
        f"FROM ledger_entries WHERE reference_id='{void_bill_id}' AND account_type='ACCOUNTS_RECEIVABLE';"
    ))
    assert void_net == 0
    print(f"[9a] Voided bill {void_bill_id}: payment rejected (HTTP {status_void_pay}), net AR effect={void_net}")

    # 9b. Late fee applied & waived -> net effect zero
    late_bill_id = unpaid_bills[1]["id"]
    psql_query(f"UPDATE bills SET due_date='2024-06-01', late_fee_from=NULL WHERE id='{late_bill_id}';")
    status, _ = api_call("/api/v1/admin/accounting/scheduler/late-fees", "POST", token=admin_token)
    assert status == 200
    fee = int(psql_query(f"SELECT late_fee_paise FROM bills WHERE id='{late_bill_id}';"))
    assert fee > 0, "no late fee was charged on a bill long past its due date"
    status, _ = api_call(f"/api/v1/admin/accounting/bills/{late_bill_id}/waive-late-fee?reason=E2E+waive", "POST", token=admin_token)
    assert status == 200
    late_net = int(psql_query(
        f"SELECT COALESCE(SUM(CASE WHEN entry_type='DEBIT' THEN amount_paise ELSE -amount_paise END), 0) "
        f"FROM ledger_entries WHERE reference_id='{late_bill_id}' AND account_type='LATE_FEE';"
    ))
    assert late_net == 0
    print(f"[9b] Late fee applied & waived on {late_bill_id}: net LATE_FEE effect={late_net}")

    # 10. Final trial balance debits == credits
    status, tb_final = api_call("/api/v1/admin/accounting/ledger/trial-balance", "GET", token=admin_token)
    assert status == 200
    assert tb_final["totalDebits"] == tb_final["totalCredits"]
    print(f"[10] Final trial balance balanced: totalDebits={tb_final['totalDebits']} == totalCredits={tb_final['totalCredits']}")

    # 11. B4 checks: flat ledger (resident & admin), resident payments + PDF receipt, P&L, balance sheet
    status, res_ledger = api_call("/api/v1/resident/accounting/ledger", "GET", token=res_token)
    assert status == 200 and len(res_ledger) > 0
    status, adm_ledger = api_call(f"/api/v1/admin/accounting/ledger/flat/{res_flat_id}", "GET", token=admin_token)
    assert status == 200 and len(adm_ledger) == len(res_ledger)
    assert res_ledger[-1]["runningBalancePaise"] == flat_ar_after_pay

    status, res_payments = api_call("/api/v1/resident/accounting/payments", "GET", token=res_token)
    assert status == 200 and any(p["id"] == payment_id for p in res_payments)

    req_pdf = urllib.request.Request(
        f"{BASE_URL}/api/v1/resident/accounting/payments/{payment_id}/receipt",
        headers={"Authorization": f"Bearer {res_token}"},
    )
    with urllib.request.urlopen(req_pdf) as pdf_resp:
        assert pdf_resp.status == 200
        pdf_bytes = pdf_resp.read(8)
        assert pdf_bytes.startswith(b"%PDF-"), f"Expected PDF header, got {pdf_bytes}"

    status, pnl = api_call(f"/api/v1/admin/accounting/reports/pnl?from=2020-01-01&to={today_str}", "GET", token=admin_token)
    assert status == 200 and pnl["netSurplusPaise"] == pnl["totalIncomePaise"] - pnl["totalExpensePaise"]

    status, bs = api_call("/api/v1/admin/accounting/reports/balance-sheet", "GET", token=admin_token)
    assert status == 200 and bs["balanced"] is True
    print(f"[11] B4 checks OK: flatLedgerEntries={len(res_ledger)}, receiptPDF=%PDF-, pnlNet={pnl['netSurplusPaise']}, balanceSheetBalanced={bs['balanced']}")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        print(f"E2E FAILED: {e}", file=sys.stderr)
        sys.exit(1)
