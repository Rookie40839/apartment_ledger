import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import 'accounting_repository.dart';

/// Downloads an Excel export from the server and opens it in another app.
Future<void> exportFile(BuildContext context, WidgetRef ref, String path, String filename) async {
  final messenger = ScaffoldMessenger.of(context);
  messenger.showSnackBar(const SnackBar(content: Text('Preparing file…')));
  try {
    final bytes = await ref.read(accountingRepositoryProvider).export(path);
    await saveAndOpenFile(bytes, filename, xlsxMime);
  } on ApiError catch (e) {
    messenger.showSnackBar(SnackBar(content: Text(e.message)));
  }
}
