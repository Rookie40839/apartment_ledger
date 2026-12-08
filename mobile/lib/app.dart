import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/theme.dart';

class App extends ConsumerWidget {
  const App({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return MaterialApp(
      title: 'ApartmentLedger',
      theme: buildTheme(),
      debugShowCheckedModeBanner: false,
      home: const Scaffold(
        body: Center(child: Text('ApartmentLedger')),
      ),
    );
  }
}
