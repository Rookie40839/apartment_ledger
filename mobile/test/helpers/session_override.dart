import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/auth/session_provider.dart';

/// A session notifier that is already signed in as [role], for widget tests.
class FixedSession extends SessionNotifier {
  FixedSession(this.role);
  final AppRole role;

  @override
  Future<Session?> build() async => Session(role: role, userType: 'X', societyId: 's1', userId: 'u1');
}

Override sessionOverride(AppRole role) => sessionProvider.overrideWith(() => FixedSession(role));
