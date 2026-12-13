import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/approvals/approvals_repository.dart';
import 'package:apartment_ledger/features/admin/approvals/approvals_screen.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo implements ApprovalsRepository {
  List<PendingRegistration> list = [
    const PendingRegistration(type: 'RESIDENT', id: 'r1', fullName: 'Asha Rao', email: 'asha@x.com', aptCode: 'GV-009',
        distanceM: 11200, accuracyM: 20),
    const PendingRegistration(type: 'ADMIN', id: 'a1', fullName: 'Kiran', email: 'k@x.com', role: 'ACCOUNTANT'),
  ];
  final approved = <String>[];
  final rejected = <(String, String)>[];

  @override
  Future<List<PendingRegistration>> pending() async => list;
  @override
  Future<void> approve(PendingRegistration p) async {
    approved.add('${p.pathType}/${p.id}');
    list = list.where((x) => x.id != p.id).toList();
  }

  @override
  Future<void> reject(PendingRegistration p, String reason) async {
    rejected.add(('${p.pathType}/${p.id}', reason));
    list = list.where((x) => x.id != p.id).toList();
  }
}

Future<_Repo> _open(WidgetTester tester, AppRole role) async {
  tester.view.physicalSize = const Size(800, 2000);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  final repo = _Repo();
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), approvalsRepositoryProvider.overrideWithValue(repo)],
    child: const MaterialApp(home: ApprovalsScreen()),
  ));
  await tester.pumpAndSettle();
  return repo;
}

void main() {
  testWidgets('lists each waiting registration with why it is waiting', (tester) async {
    await _open(tester, AppRole.admin);
    expect(find.text('Asha Rao'), findsOneWidget);
    expect(find.text('Resident · GV-009'), findsOneWidget);
    expect(find.text('11.2 km from the society, accuracy ±20 m'), findsOneWidget);
    expect(find.text('Staff · ACCOUNTANT'), findsOneWidget);
    expect(find.text('No location was sent'), findsOneWidget);
  });

  testWidgets('approve asks first, then calls the right endpoint and refreshes', (tester) async {
    final repo = await _open(tester, AppRole.superAdmin);
    await tester.tap(find.widgetWithText(FilledButton, 'Approve').first);
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Approve').last); // the dialog's button
    await tester.pumpAndSettle();
    expect(repo.approved, ['resident/r1']);
    expect(find.text('Asha Rao'), findsNothing);
  });

  testWidgets('reject needs a reason before anything is sent', (tester) async {
    final repo = await _open(tester, AppRole.admin);
    await tester.tap(find.widgetWithText(OutlinedButton, 'Reject').last);
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Reject'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Enter a reason'), findsOneWidget);
    expect(repo.rejected, isEmpty);

    await tester.enterText(find.widgetWithText(TextField, 'Reason'), '  Not on the staff list  ');
    await tester.tap(find.widgetWithText(FilledButton, 'Reject'));
    await tester.pumpAndSettle();
    expect(repo.rejected, [('admin/a1', 'Not on the staff list')]);
  });

  for (final role in [AppRole.accountant, AppRole.auditor]) {
    testWidgets('${role.name} sees the list read-only, with no Approve or Reject', (tester) async {
      await _open(tester, role);
      expect(find.text('Asha Rao'), findsOneWidget);
      expect(find.text('Approve'), findsNothing);
      expect(find.text('Reject'), findsNothing);
    });
  }

  test('rejection reasons are 1 to 500 characters', () {
    expect(rejectionReasonError('   '), isNotNull);
    expect(rejectionReasonError('x' * 501), isNotNull);
    expect(rejectionReasonError('Wrong flat'), isNull);
  });

  test('only SUPER_ADMIN and ADMIN may decide', () {
    expect(AppRole.values.where((r) => r.canApproveRegistrations).toSet(), {AppRole.admin, AppRole.superAdmin});
  });

  test('parses the server shape and picks the path type', () {
    final p = PendingRegistration.fromJson({
      'type': 'RESIDENT', 'id': 'x', 'fullName': 'A', 'email': 'a@x.com', 'distanceM': 640, 'accuracyM': null,
    });
    expect(p.pathType, 'resident');
    expect(p.locationText, '640 m from the society, accuracy unknown');
  });
}
