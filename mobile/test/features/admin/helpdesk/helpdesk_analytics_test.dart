import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_repository.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_screen.dart';
import 'package:apartment_ledger/features/helpdesk/helpdesk_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo extends Fake implements AdminHelpdeskRepository {
  _Repo(this.a);
  final HelpdeskAnalytics a;
  @override
  Future<HelpdeskAnalytics> analytics() async => a;
  @override
  Future<List<ComplaintCategory>> categories() async =>
      const [ComplaintCategory(id: 'c1', name: 'Plumbing'), ComplaintCategory(id: 'c2', name: 'Electricity')];
  @override
  Future<PageOf<Complaint>> complaintPage(ComplaintQuery query) async => PageOf.single(const []);
}

Future<void> _open(WidgetTester tester, HelpdeskAnalytics a) async {
  tester.view.physicalSize = const Size(800, 1600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [adminHelpdeskRepositoryProvider.overrideWithValue(_Repo(a))],
    child: const MaterialApp(home: AdminHelpdeskScreen()),
  ));
  await tester.pumpAndSettle();
  await tester.tap(find.text('Analytics'));
  await tester.pumpAndSettle();
}

void main() {
  test('parses the analytics response', () {
    final a = HelpdeskAnalytics.fromJson({
      'totalComplaints': 13, 'openComplaints': 5, 'inProgressComplaints': 1, 'resolvedComplaints': 4, 'closedComplaints': 3,
      'openComplaintsByCategory': {'c1': 3, 'c2': 2}, 'averageResolutionTimeHours': 57.6,
    });
    expect(a.open, 5);
    expect(a.inProgress, 1);
    expect(a.openByCategory, {'c1': 3, 'c2': 2});
    expect(resolutionLabel(a.averageResolutionHours), '2.4 days');
    expect(resolutionLabel(6.2), '6 hours');
    expect(resolutionLabel(null), isNull);
  });

  testWidgets('Analytics shows counts, average time and open complaints by named category', (tester) async {
    await _open(tester, const HelpdeskAnalytics(
        total: 12, open: 5, resolved: 4, closed: 3, openByCategory: {'c1': 3, 'c2': 2}, averageResolutionHours: 57.6));
    expect(find.text('Tickets'), findsOneWidget);
    expect(find.text('5'), findsOneWidget);
    expect(find.text('2.4 days'), findsOneWidget);
    expect(find.text('Plumbing'), findsOneWidget);
    expect(find.text('Electricity'), findsOneWidget);
  });

  testWidgets('no complaints: an empty state, not zeros', (tester) async {
    await _open(tester, const HelpdeskAnalytics(total: 0, open: 0, resolved: 0, closed: 0, openByCategory: {}));
    expect(find.text('No complaints yet.'), findsOneWidget);
    expect(find.text('Average time to resolve'), findsNothing);
  });
}
