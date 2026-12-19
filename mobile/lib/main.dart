import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'app.dart';

void main() {
  _registerFontLicenses();
  runApp(const ProviderScope(child: App()));
}

/// The bundled fonts are OFL-1.1, which asks for the licence to travel with them.
void _registerFontLicenses() {
  LicenseRegistry.addLicense(() async* {
    for (final (family, file) in const [('DM Sans', 'DMSans-OFL.txt'), ('DM Mono', 'DMMono-OFL.txt')]) {
      yield LicenseEntryWithLineBreaks([family], await rootBundle.loadString('assets/fonts/$file'));
    }
  });
}
