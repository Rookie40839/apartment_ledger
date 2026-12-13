import 'package:apartment_ledger/core/role.dart';
import 'package:apartment_ledger/features/ads/ads_repository.dart';
import 'package:apartment_ledger/core/theme.dart';
import 'package:apartment_ledger/shared/ad_strip.dart';
import 'package:apartment_ledger/shared/amount_text.dart';
import 'package:apartment_ledger/shared/app_top_bar.dart';
import 'package:apartment_ledger/shared/dark_pill_fab.dart';
import 'package:apartment_ledger/shared/eyebrow_label.dart';
import 'package:apartment_ledger/shared/filter_chips.dart';
import 'package:apartment_ledger/shared/hero_card.dart';
import 'package:apartment_ledger/shared/segmented_tabs.dart';
import 'package:apartment_ledger/shared/stat_tile.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

class _NoAds implements AdsRepository {
  @override
  Future<HouseAd?> fetch(String placement, String screen) async => null;
}

/// Light-theme goldens for each DS1 shared widget. Regenerate with:
///   flutter test --update-goldens test/goldens
Future<void> _golden(WidgetTester tester, String name, Widget child, {Size size = const Size(400, 160)}) async {
  tester.view.physicalSize = size * 2;
  tester.view.devicePixelRatio = 2;
  addTearDown(tester.view.reset);
  await tester.pumpWidget(MaterialApp(
    debugShowCheckedModeBanner: false,
    theme: buildTheme(),
    home: Scaffold(body: Padding(padding: const EdgeInsets.all(16), child: Align(alignment: Alignment.topLeft, child: child))),
  ));
  await tester.pumpAndSettle();
  await expectLater(find.byType(Scaffold), matchesGoldenFile('goldens/$name.png'));
}

void main() {
  testWidgets('AppTopBar, resident with apt code and unread notifications', (tester) async {
    tester.view.physicalSize = const Size(800, 160);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: buildTheme(),
      home: Scaffold(
        appBar: AppTopBarView(rolePill: rolePillText(AppRole.resident, 'GRE000042'), unread: 3, initials: 'PR'),
        body: const SizedBox(),
      ),
    ));
    await tester.pumpAndSettle();
    await expectLater(find.byType(Scaffold), matchesGoldenFile('goldens/app_top_bar_resident.png'));
  });

  testWidgets('AppTopBar, admin, nothing unread, initials not loaded yet', (tester) async {
    tester.view.physicalSize = const Size(800, 160);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(
      debugShowCheckedModeBanner: false,
      theme: buildTheme(),
      home: Scaffold(
        appBar: AppTopBarView(rolePill: rolePillText(AppRole.admin, null), unread: 0, initials: ''),
        body: const SizedBox(),
      ),
    ));
    await tester.pumpAndSettle();
    await expectLater(find.byType(Scaffold), matchesGoldenFile('goldens/app_top_bar_admin.png'));
  });

  testWidgets('EyebrowLabel', (tester) async {
    await _golden(tester, 'eyebrow_label', const EyebrowLabel('December 2026 · collections'), size: const Size(400, 60));
  });

  testWidgets('HeroCard with progress and link', (tester) async {
    await _golden(
      tester,
      'hero_card',
      HeroCard(
        eyebrow: 'December 2026 · collections',
        amountPaise: 184000000,
        trailing: 'of ₹24,60,000',
        progress: 0.75,
        subLine: '75% collected · 17 flats are behind',
        linkText: 'Open collection report',
        onLink: () {},
      ),
      size: const Size(400, 240),
    );
  });

  testWidgets('HeroCard overdue', (tester) async {
    await _golden(
      tester,
      'hero_card_overdue',
      const HeroCard(eyebrow: 'Overdue · pay today', amountPaise: 520000, subLine: 'December bill was due on 10 Dec.', overdue: true),
      size: const Size(400, 180),
    );
  });

  testWidgets('StatTile with an amount, a count and a bar', (tester) async {
    await _golden(
      tester,
      'stat_tile',
      const Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Expanded(
          child: StatTile(label: 'Outstanding', value: AmountText(62000000, fontSize: 24, color: AppColors.danger), caption: '17 defaulters'),
        ),
        SizedBox(width: 12),
        Expanded(child: StatTile(label: 'Total residents', value: Text('118'), caption: '98% flats occupied', progress: 0.98)),
      ]),
      size: const Size(400, 160),
    );
  });

  testWidgets('AmountText sizes, paise and negatives', (tester) async {
    await _golden(
      tester,
      'amount_text',
      const Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        AmountText(1234567800, fontSize: 34),
        AmountText(150050, fontSize: 20),
        AmountText(-250000, fontSize: 16, color: AppColors.danger),
        AmountText(500000, fontSize: 16, alwaysShowPaise: true),
      ]),
      size: const Size(400, 180),
    );
  });

  testWidgets('SegmentedTabs', (tester) async {
    await _golden(
      tester,
      'segmented_tabs',
      SegmentedTabs<int>(segments: const [(0, 'Flats'), (1, 'Residents')], selected: 0, onChanged: (_) {}),
      size: const Size(400, 80),
    );
  });

  testWidgets('FilterChips', (tester) async {
    await _golden(
      tester,
      'filter_chips',
      FilterChips<String>(
        options: const [('ALL', 'All'), ('PAID', 'Paid'), ('PENDING', 'Pending'), ('OVERDUE', 'Overdue')],
        selected: 'PAID',
        onSelected: (_) {},
      ),
      size: const Size(400, 80),
    );
  });

  testWidgets('DarkPillFab', (tester) async {
    await _golden(tester, 'dark_pill_fab', DarkPillFab(label: 'Raise new complaint', onPressed: () {}), size: const Size(400, 90));
  });

  testWidgets('AdStrip takes no space when there is no ad', (tester) async {
    await _golden(
      tester,
      'ad_strip_empty',
      ProviderScope(
        overrides: [adsRepositoryProvider.overrideWithValue(_NoAds())],
        child: const Column(children: [
          Card(child: SizedBox(height: 40, width: double.infinity)),
          AdStrip(placement: AdPlacement.top, screen: 'HOME'),
          Card(child: SizedBox(height: 40, width: double.infinity)),
        ]),
      ),
      size: const Size(400, 140),
    );
    expect(tester.getSize(find.byType(AdStrip)), Size.zero);
  });
}
