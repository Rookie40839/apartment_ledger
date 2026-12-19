import 'package:apartment_ledger/core/api_error.dart';
import 'package:apartment_ledger/features/ads/ads_repository.dart';
import 'package:apartment_ledger/shared/ad_strip.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _Repo implements AdsRepository {
  _Repo(this.result, {this.error = false});
  final HouseAd? result;
  final bool error;
  final calls = <(String, String)>[];

  @override
  Future<HouseAd?> fetch(String placement, String screen) async {
    calls.add((placement, screen));
    if (error) throw const ApiError('offline');
    return result;
  }
}

const _ad = HouseAd(id: 'a1', title: 'Metro Movers', body: 'Flat shifting quote in 24 hours', linkUrl: 'https://movers.example.com');

Future<_Repo> _pump(WidgetTester tester, _Repo repo, {String screen = 'HOME', AdPlacement placement = AdPlacement.top}) async {
  await tester.pumpWidget(ProviderScope(
    overrides: [adsRepositoryProvider.overrideWithValue(repo)],
    child: MaterialApp(
      home: Scaffold(
        body: Column(children: [
          const SizedBox(key: Key('above'), height: 50),
          AdStrip(placement: placement, screen: screen),
          const SizedBox(key: Key('below'), height: 50),
        ]),
      ),
    ),
  ));
  await tester.pumpAndSettle();
  return repo;
}

double _gap(WidgetTester tester) =>
    tester.getTopLeft(find.byKey(const Key('below'))).dy - tester.getBottomLeft(find.byKey(const Key('above'))).dy;

void main() {
  testWidgets('no ad: nothing is drawn and no gap is left', (tester) async {
    final repo = await _pump(tester, _Repo(null));
    expect(repo.calls, [('TOP', 'HOME')]);
    expect(find.text('AD'), findsNothing);
    expect(_gap(tester), 0);
  });

  testWidgets('an error is treated like no ad', (tester) async {
    await _pump(tester, _Repo(null, error: true), placement: AdPlacement.bottom);
    expect(find.text('AD'), findsNothing);
    expect(_gap(tester), 0);
  });

  testWidgets('an ad is labelled AD and shows its title and text', (tester) async {
    await _pump(tester, _Repo(_ad));
    expect(find.text('AD'), findsOneWidget);
    expect(find.text('Metro Movers'), findsOneWidget);
    expect(find.text('Flat shifting quote in 24 hours'), findsOneWidget);
    expect(find.text('MM'), findsOneWidget); // the advertiser's initials tile
    expect(_gap(tester), greaterThan(0));
  });

  testWidgets('ad-free screens never ask the server', (tester) async {
    for (final screen in adFreeScreens) {
      final repo = await _pump(tester, _Repo(_ad), screen: screen);
      expect(repo.calls, isEmpty, reason: screen);
      expect(find.text('AD'), findsNothing, reason: screen);
    }
  });

  test('only https links are ever opened', () {
    HouseAd link(String url) => HouseAd(id: 'x', title: 't', linkUrl: url);
    expect(link('https://ok.example.com/x').safeLink, isNotNull);
    expect(link('http://plain.example.com').safeLink, isNull);
    expect(link('javascript:alert(1)').safeLink, isNull);
    expect(link('intent://scan#Intent;end').safeLink, isNull);
    expect(link('https:///nohost').safeLink, isNull);
  });

  testWidgets('a non-https ad is shown without a tap target', (tester) async {
    await _pump(tester, _Repo(const HouseAd(id: 'b', title: 'Odd link', linkUrl: 'http://x.example')));
    expect(find.text('Odd link'), findsOneWidget);
    expect(find.byIcon(Icons.open_in_new), findsNothing);
    final ink = tester.widget<InkWell>(find.descendant(of: find.byType(HouseAdCard), matching: find.byType(InkWell)));
    expect(ink.onTap, isNull);
  });

  test('parses the server shape', () {
    final ad = HouseAd.fromJson({'id': 'i', 'title': 'T', 'body': null, 'imageUrl': null, 'linkUrl': 'https://a.b', 'placement': 'TOP'});
    expect(ad.title, 'T');
    expect(ad.body, isNull);
  });
}
