import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/core/router.dart';
import 'package:apartment_ledger/core/version_check.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';

import '../helpers/session_override.dart';

AsyncValue<Session?> _as(AppRole r) =>
    AsyncData(Session(role: r, userType: 'X', societyId: 's'));

const _out = AsyncData<Session?>(null);
const _required = AsyncData(VersionCheck(VersionStatus.updateRequired, updateUrl: 'https://x.y'));
const _available = AsyncData(VersionCheck(VersionStatus.updateAvailable, updateUrl: 'https://x.y'));

void main() {
  group('version check', () {
    test('while it loads everything waits on the splash, even with a session', () {
      const loading = AsyncLoading<VersionCheck>();
      expect(redirectFor(_out, '/', loading), isNull);
      expect(redirectFor(_out, '/login', loading), '/');
      expect(redirectFor(_as(AppRole.resident), '/resident', loading), '/');
    });

    test('a required update holds every path on /update', () {
      for (final session in [_out, _as(AppRole.resident), _as(AppRole.admin), const AsyncLoading<Session?>()]) {
        for (final p in ['/', '/login', '/register/invite', '/resident', '/admin/billing']) {
          expect(redirectFor(session, p, _required), '/update', reason: '$session $p');
        }
        expect(redirectFor(session, '/update', _required), isNull);
      }
    });

    test('an optional update does not change routing', () {
      expect(redirectFor(_out, '/login', _available), isNull);
      expect(redirectFor(_out, '/', _available), '/login');
      expect(redirectFor(_as(AppRole.resident), '/resident', _available), isNull);
    });

    test('a failed check does not block (fail open)', () {
      final failed = AsyncError<VersionCheck>(Exception('offline'), StackTrace.empty);
      expect(redirectFor(_out, '/', failed), '/login');
      expect(redirectFor(_as(AppRole.admin), '/', failed), '/admin');
    });

    test('/update is not reachable once no update is required', () {
      expect(redirectFor(_out, '/update'), '/login');
      expect(redirectFor(_as(AppRole.resident), '/update', _available), '/resident');
    });
  });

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

  test('signed out users can open the registration screens', () {
    const out = AsyncData<Session?>(null);
    for (final p in ['/register', '/register/society', '/register/invite', '/register/resident', '/register/admin']) {
      expect(redirectFor(out, p), isNull, reason: p);
    }
  });

  test('only /register itself and paths under it are public', () {
    const out = AsyncData<Session?>(null);
    expect(redirectFor(out, '/registered'), '/login');
    expect(redirectFor(out, '/registerX/society'), '/login');
    expect(isPublicPath('/register/society'), isTrue);
    expect(isPublicPath('/admin/register'), isFalse);
  });

  test('signed in users are sent home from the registration screens', () {
    expect(redirectFor(_as(AppRole.resident), '/register/invite'), '/resident');
    expect(redirectFor(_as(AppRole.superAdmin), '/register/society'), '/admin');
  });

  test('while the session loads, registration screens wait on the splash too', () {
    expect(redirectFor(const AsyncLoading<Session?>(), '/register/society'), '/');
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

  test('FT6: the account status screen is public, and signed-in users are sent home from it', () {
    const out = AsyncData<Session?>(null);
    expect(redirectFor(out, '/account-status'), isNull);
    expect(isPublicPath('/account-status'), isTrue);
    expect(redirectFor(_as(AppRole.resident), '/account-status'), '/resident');
    expect(redirectFor(_as(AppRole.admin), '/account-status'), '/admin');
  });

  test('FT6: profile and approvals stay inside each role\'s own area', () {
    const out = AsyncData<Session?>(null);
    for (final p in ['/resident/profile', '/admin/profile', '/admin/more/approvals']) {
      expect(redirectFor(out, p), '/login', reason: p);
    }
    expect(redirectFor(_as(AppRole.resident), '/resident/profile'), isNull);
    expect(redirectFor(_as(AppRole.resident), '/admin/profile'), '/resident');
    expect(redirectFor(_as(AppRole.resident), '/admin/more/approvals'), '/resident');
    for (final r in AppRole.values.where((r) => r.isStaff)) {
      expect(redirectFor(_as(r), '/admin/profile'), isNull, reason: r.name);
      expect(redirectFor(_as(r), '/admin/more/approvals'), isNull, reason: r.name);
      expect(redirectFor(_as(r), '/resident/profile'), '/admin', reason: r.name);
    }
  });

  test('a path that only starts with the home name is not the home area', () {
    expect(redirectFor(_as(AppRole.admin), '/administrator'), '/admin');
  });

  group('DS3 bottom tabs', () {
    late ProviderContainer container;
    late GoRouter router;

    setUp(() {
      container = ProviderContainer(overrides: [
        sessionOverride(AppRole.resident),
        versionCheckProvider.overrideWith((ref) async => VersionCheck.ok),
      ]);
      router = container.read(routerProvider);
    });
    tearDown(() => container.dispose());

    GoRoute? routeFor(String path) {
      final m = router.configuration.findMatch(Uri.parse(path));
      if (m.isEmpty || m.isError) return null;
      return m.last.route;
    }

    List<String> tabPaths(int shellIndex) {
      final shells = router.configuration.routes.whereType<StatefulShellRoute>().toList();
      return [for (final b in shells[shellIndex].branches) (b.routes.first as GoRoute).path];
    }

    test('resident tabs are Home / Dues / Ledger / Helpdesk / Alerts', () {
      expect(tabPaths(0), ['/resident', '/resident/dues', '/resident/ledger', '/resident/helpdesk', '/resident/alerts']);
    });

    test('admin tabs are Home / Residents / Billing / Ledger / Helpdesk', () {
      expect(tabPaths(1), ['/admin', '/admin/residents', '/admin/billing', '/admin/ledger', '/admin/helpdesk']);
    });

    test('every path from before DS3 still resolves to a screen or a redirect', () {
      const before = [
        '/resident', '/resident/notifications', '/resident/profile', '/resident/delete-account',
        '/resident/change-password', '/resident/dues', '/resident/dues/ledger', '/resident/dues/bill/b1',
        '/resident/helpdesk', '/resident/helpdesk/new', '/resident/helpdesk/c/c1', '/resident/community',
        '/resident/documents', '/admin', '/admin/notifications', '/admin/profile', '/admin/delete-account',
        '/admin/change-password', '/admin/billing', '/admin/ledger', '/admin/helpdesk', '/admin/more',
        '/admin/more/expenses', '/admin/more/flats', '/admin/more/invites', '/admin/more/community',
        '/admin/more/documents', '/admin/more/settings', '/admin/more/audit', '/admin/more/approvals',
      ];
      for (final p in before) {
        final r = routeFor(p);
        expect(r, isNotNull, reason: p);
        expect(r!.builder != null || r.redirect != null, isTrue, reason: p);
      }
    });

    test('moved paths redirect to a screen that exists, and nothing else redirects', () {
      expect(legacyRedirects, {
        '/resident/dues/ledger': '/resident/ledger',
        '/resident/notifications': '/resident/alerts',
        '/admin/more/flats': '/admin/residents',
      });
      for (final e in legacyRedirects.entries) {
        expect(routeFor(e.key)?.redirect, isNotNull, reason: e.key);
        expect(routeFor(e.value)?.builder, isNotNull, reason: e.value);
      }
      for (final p in ['/resident/community', '/resident/documents', '/admin/more/approvals']) {
        expect(routeFor(p)?.builder, isNotNull, reason: '$p keeps its own screen');
      }
    });

    test('new tabs stay inside each role\'s own area', () {
      for (final p in ['/resident/ledger', '/resident/alerts']) {
        expect(redirectFor(_as(AppRole.resident), p), isNull, reason: p);
        expect(redirectFor(_as(AppRole.admin), p), '/admin', reason: p);
        expect(redirectFor(_out, p), '/login', reason: p);
      }
      for (final r in AppRole.values.where((r) => r.isStaff)) {
        expect(redirectFor(_as(r), '/admin/residents'), isNull, reason: r.name);
      }
      expect(redirectFor(_as(AppRole.resident), '/admin/residents'), '/resident');
    });
  });
}
