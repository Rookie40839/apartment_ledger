import 'package:apartment_ledger/core/paging.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_repository.dart';
import 'package:apartment_ledger/features/admin/helpdesk/admin_helpdesk_screen.dart';
import 'package:apartment_ledger/features/helpdesk/helpdesk_repository.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import '../../../helpers/session_override.dart';

class _Repo extends Fake implements AdminHelpdeskRepository {
  _Repo(this.cats);
  List<ComplaintCategory> cats;
  @override
  Future<List<ComplaintCategory>> categories() async => cats;
  @override
  Future<PageOf<Complaint>> complaintPage(ComplaintQuery query) async => PageOf.single(const []);
  @override
  Future<HelpdeskAnalytics> analytics() async =>
      const HelpdeskAnalytics(total: 0, open: 0, resolved: 0, closed: 0, openByCategory: {});
  @override
  Future<void> addCategory(String name) async => cats = [...cats, ComplaintCategory(id: 'new', name: name)];
  @override
  Future<void> renameCategory(String id, String name) async =>
      cats = [for (final c in cats) c.id == id ? ComplaintCategory(id: id, name: name, active: c.active) : c];
  @override
  Future<void> setCategoryActive(String id, bool active) async =>
      cats = [for (final c in cats) c.id == id ? ComplaintCategory(id: id, name: c.name, active: active) : c];
}

Future<void> _open(WidgetTester tester, _Repo repo, AppRole role) async {
  tester.view.physicalSize = const Size(800, 1600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(ProviderScope(
    overrides: [adminHelpdeskRepositoryProvider.overrideWithValue(repo), sessionOverride(role)],
    child: const MaterialApp(home: AdminHelpdeskScreen()),
  ));
  await tester.pumpAndSettle();
}

void main() {
  test('a category says whether it is on; an older server that does not say means on', () {
    expect(ComplaintCategory.fromJson({'id': 'c1', 'name': 'Lift', 'active': false}).active, isFalse);
    expect(ComplaintCategory.fromJson({'id': 'c1', 'name': 'Lift'}).active, isTrue);
  });

  testWidgets('an admin with no categories is warned and can add one', (tester) async {
    final repo = _Repo(const []);
    await _open(tester, repo, AppRole.admin);
    await tester.tap(find.text('Categories'));
    await tester.pumpAndSettle();
    expect(find.text('No category is on, so residents cannot raise complaints.'), findsOneWidget);

    await tester.tap(find.text('Add category'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), ' Parking ');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    expect(find.text('Parking'), findsOneWidget);
    expect(find.text('No category is on, so residents cannot raise complaints.'), findsNothing);
  });

  testWidgets('an admin can rename a category and turn it off', (tester) async {
    final repo = _Repo(const [ComplaintCategory(id: 'c1', name: 'Lift')]);
    await _open(tester, repo, AppRole.admin);
    await tester.tap(find.text('Categories'));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Rename'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'Elevator');
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();
    expect(find.text('Elevator'), findsOneWidget);

    await tester.tap(find.byType(Switch));
    await tester.pumpAndSettle();
    expect(repo.cats.single.active, isFalse);
    expect(tester.widget<Switch>(find.byType(Switch)).value, isFalse);
  });

  testWidgets('an accountant can read the helpdesk but not manage categories', (tester) async {
    await _open(tester, _Repo(const []), AppRole.accountant);
    expect(find.text('Analytics'), findsOneWidget);
    expect(find.text('Categories'), findsNothing);
  });
}
