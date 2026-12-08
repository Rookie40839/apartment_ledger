import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/core/router.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';

AsyncValue<Session?> _as(AppRole r) =>
    AsyncData(Session(role: r, userType: 'X', societyId: 's'));

void main() {
  test('while the session loads everything waits on the splash', () {
    const loading = AsyncLoading<Session?>();
    expect(redirectFor(loading, '/'), isNull);
    expect(redirectFor(loading, '/login'), '/');
  });

  test('signed out users can only see login and forgot-password', () {
    const out = AsyncData<Session?>(null);
    expect(redirectFor(out, '/login'), isNull);
    expect(redirectFor(out, '/forgot'), isNull);
    expect(redirectFor(out, '/'), '/login');
    expect(redirectFor(out, '/resident'), '/login');
    expect(redirectFor(out, '/admin/billing'), '/login');
  });

  test('residents stay in /resident and are bounced from everything else', () {
    final s = _as(AppRole.resident);
    expect(redirectFor(s, '/resident'), isNull);
    expect(redirectFor(s, '/resident/dues'), isNull);
    expect(redirectFor(s, '/admin'), '/resident');
    expect(redirectFor(s, '/login'), '/resident');
    expect(redirectFor(s, '/'), '/resident');
  });

  test('every staff role stays in /admin and is bounced from /resident', () {
    for (final r in AppRole.values.where((r) => r.isStaff)) {
      final s = _as(r);
      expect(redirectFor(s, '/admin'), isNull, reason: r.name);
      expect(redirectFor(s, '/admin/billing'), isNull, reason: r.name);
      expect(redirectFor(s, '/resident'), '/admin', reason: r.name);
      expect(redirectFor(s, '/login'), '/admin', reason: r.name);
    }
  });

  test('a path that only starts with the home name is not the home area', () {
    expect(redirectFor(_as(AppRole.admin), '/administrator'), '/admin');
  });
}
