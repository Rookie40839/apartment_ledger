import 'package:flutter/foundation.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/phone_verification.dart';
import 'registration_validation.dart';

enum VerifyStage { idle, sending, codeSent, confirming, verified }

/// State of verifying one mobile number by SMS on a registration form.
class MobileVerification extends ChangeNotifier {
  MobileVerification(this._verifier);
  final PhoneVerifier _verifier;

  VerifyStage stage = VerifyStage.idle;
  String? error;
  String? _verifiedNumber;
  String? _token;

  /// The Firebase ID token to send with the registration, once verified.
  String? get token => _token;

  bool isVerifiedFor(String typedNumber) =>
      stage == VerifyStage.verified && _verifiedNumber == toE164(typedNumber) && _token != null;

  /// Call when the number field changes: a verification only counts for the number it was done for.
  void numberChanged(String typedNumber) {
    if (stage == VerifyStage.idle) return;
    if (stage == VerifyStage.verified && _verifiedNumber == toE164(typedNumber)) return;
    stage = VerifyStage.idle;
    error = null;
    _verifiedNumber = null;
    _token = null;
    notifyListeners();
  }

  Future<void> sendCode(String typedNumber) async {
    if (validateMobile(typedNumber) != null || stage == VerifyStage.sending) return;
    stage = VerifyStage.sending;
    error = null;
    notifyListeners();
    try {
      await _verifier.sendCode(toE164(typedNumber));
      stage = VerifyStage.codeSent;
    } on PhoneVerificationException catch (e) {
      stage = VerifyStage.idle;
      error = e.message;
    }
    notifyListeners();
  }

  Future<void> confirm(String code, String typedNumber) async {
    if (stage != VerifyStage.codeSent) return;
    if (code.trim().length < 4) {
      error = 'Enter the code from the SMS.';
      notifyListeners();
      return;
    }
    stage = VerifyStage.confirming;
    error = null;
    notifyListeners();
    try {
      _token = await _verifier.confirm(code);
      _verifiedNumber = toE164(typedNumber);
      stage = VerifyStage.verified;
    } on PhoneVerificationException catch (e) {
      stage = VerifyStage.codeSent;
      error = e.message;
    }
    notifyListeners();
  }
}

/// Sits under the mobile number field: send the code, enter it, see the tick.
class MobileVerifyBox extends StatefulWidget {
  const MobileVerifyBox({super.key, required this.controller, required this.mobile});
  final MobileVerification controller;
  final TextEditingController mobile;

  @override
  State<MobileVerifyBox> createState() => _MobileVerifyBoxState();
}

class _MobileVerifyBoxState extends State<MobileVerifyBox> {
  final _code = TextEditingController();

  @override
  void initState() {
    super.initState();
    widget.mobile.addListener(_onMobile);
  }

  @override
  void dispose() {
    widget.mobile.removeListener(_onMobile);
    _code.dispose();
    super.dispose();
  }

  void _onMobile() => widget.controller.numberChanged(widget.mobile.text);

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: widget.controller,
      builder: (context, _) {
        final c = widget.controller;
        final Widget body;
        switch (c.stage) {
          case VerifyStage.verified:
            body = const Row(children: [
              Icon(Icons.check_circle, color: Colors.green, size: 18),
              SizedBox(width: 6),
              Text('Mobile number verified'),
            ]);
          case VerifyStage.codeSent:
          case VerifyStage.confirming:
            final busy = c.stage == VerifyStage.confirming;
            body = Row(children: [
              Expanded(
                child: TextField(
                  controller: _code,
                  keyboardType: TextInputType.number,
                  maxLength: 6,
                  decoration: const InputDecoration(labelText: 'SMS code', counterText: ''),
                ),
              ),
              const SizedBox(width: 8),
              FilledButton(
                onPressed: busy ? null : () => c.confirm(_code.text, widget.mobile.text),
                child: busy
                    ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('Verify'),
              ),
              TextButton(onPressed: busy ? null : () => c.sendCode(widget.mobile.text), child: const Text('Resend')),
            ]);
          case VerifyStage.idle:
          case VerifyStage.sending:
            final sending = c.stage == VerifyStage.sending;
            body = Align(
              alignment: Alignment.centerLeft,
              child: OutlinedButton(
                onPressed: sending ? null : () => c.sendCode(widget.mobile.text),
                child: sending
                    ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('Send SMS code'),
              ),
            );
        }
        return Padding(
          padding: const EdgeInsets.only(top: 8),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            body,
            if (c.error != null)
              Padding(
                padding: const EdgeInsets.only(top: 4),
                child: Text(c.error!, style: TextStyle(color: Theme.of(context).colorScheme.error, fontSize: 12)),
              ),
          ]),
        );
      },
    );
  }
}
