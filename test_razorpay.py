import hmac
import hashlib
import json
import urllib.request
import urllib.error

secret = 'mock_webhook_secret'
payload = json.dumps({'event': 'payment.captured', 'payload': {'payment': {'entity': {'id': 'pay_test123', 'order_id': 'order_test123', 'amount': 500000}}}})
sig = hmac.new(secret.encode('utf-8'), payload.encode('utf-8'), hashlib.sha256).hexdigest()

endpoints = ['/api/webhooks/razorpay', '/api/v1/webhooks/razorpay']

for ep in endpoints:
    url = f'http://localhost:8080{ep}'
    print(f'=== Testing Endpoint: {ep} ===')
    
    # 1. Signed (valid)
    req_valid = urllib.request.Request(
        url,
        data=payload.encode('utf-8'),
        headers={'Content-Type': 'application/json', 'X-Razorpay-Signature': sig},
        method='POST'
    )
    try:
        with urllib.request.urlopen(req_valid) as resp:
            print(f'Signed call to {ep}:')
            print(f'  Request Headers: Content-Type: application/json, X-Razorpay-Signature: {sig}')
            print(f'  Request Body: {payload}')
            print(f'  Response Status: {resp.status}')
            print(f'  Response Body: {resp.read().decode("utf-8")}')
    except urllib.error.HTTPError as e:
        print(f'Signed call to {ep} failed: {e.code} {e.read().decode("utf-8")}')

    # 2. Bad Signature (invalid)
    req_invalid = urllib.request.Request(
        url,
        data=payload.encode('utf-8'),
        headers={'Content-Type': 'application/json', 'X-Razorpay-Signature': 'invalid_hmac_signature'},
        method='POST'
    )
    try:
        with urllib.request.urlopen(req_invalid) as resp:
            print(f'Invalid signature call to {ep}: Response {resp.status}')
    except urllib.error.HTTPError as e:
        print(f'Unsigned/Bad-sig call to {ep}:')
        print(f'  Request Headers: Content-Type: application/json, X-Razorpay-Signature: invalid_hmac_signature')
        print(f'  Request Body: {payload}')
        print(f'  Response Status: {e.code}')
        print(f'  Response Body: {e.read().decode("utf-8")}\n')
