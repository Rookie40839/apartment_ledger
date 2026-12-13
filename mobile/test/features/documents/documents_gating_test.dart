import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/documents/documents_repository.dart';
import 'package:apartment_ledger/features/documents/documents_screen.dart';

import '../../helpers/session_override.dart';

class _Repo extends Fake implements DocumentsRepository {
  @override
  Future<List<DocumentCategory>> categories() async => [const DocumentCategory(id: 'c1', name: 'Bylaws')];

  @override
  Future<List<SocietyDocument>> documents() async =>
      [const SocietyDocument(id: 'd1', title: 'Society rules', pinned: false, archived: false, categoryId: 'c1')];
}

Future<void> _open(WidgetTester tester, AppRole role) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [sessionOverride(role), documentsRepositoryProvider.overrideWithValue(_Repo())],
    child: const MaterialApp(home: DocumentsScreen()),
  ));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('resident sees documents grouped by category, with no upload or manage actions', (tester) async {
    await _open(tester, AppRole.resident);
    expect(find.text('BYLAWS'), findsOneWidget); // DS3: category headings are eyebrow labels
    expect(find.text('Society rules'), findsOneWidget);
    expect(find.text('Upload'), findsNothing);
    expect(find.byType(PopupMenuButton<String>), findsNothing);
  });

  testWidgets('admin can upload and manage', (tester) async {
    await _open(tester, AppRole.admin);
    expect(find.text('Upload'), findsOneWidget);
    expect(find.byType(PopupMenuButton<String>), findsOneWidget);
  });

  test('documentContentTypeFor accepts PDFs and photos only', () {
    expect(documentContentTypeFor('a.PDF'), 'application/pdf');
    expect(documentContentTypeFor('a.jpg'), 'image/jpeg');
    expect(documentContentTypeFor('a.docx'), isNull);
  });
}
