import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/app.dart';

void main() {
  testWidgets('App shows the ApartmentLedger splash', (tester) async {
    await tester.pumpWidget(const ProviderScope(child: App()));
    expect(find.text('ApartmentLedger'), findsOneWidget);
  });
}
