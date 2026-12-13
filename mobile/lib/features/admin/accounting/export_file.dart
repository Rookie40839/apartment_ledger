import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/file_download.dart';
import 'accounting_repository.dart';

/// Downloads an export from the server and opens it in another app: Excel by default, or a
/// PDF when [filename] ends in .pdf.
Future<void> exportFile(BuildContext context, WidgetRef ref, String path, String filename) async {
  final messenger = ScaffoldMessenger.of(context);
  messenger.showSnackBar(const SnackBar(content: Text('Preparing file…')));
  try {
    final bytes = await ref.read(accountingRepositoryProvider).export(path);
    if (filename.endsWith('.pdf')) {
      await saveAndOpenPdf(bytes, filename);
    } else {
      await saveAndOpenFile(bytes, filename, xlsxMime);
    }
  } on ApiError catch (e) {
    messenger.showSnackBar(SnackBar(content: Text(e.message)));
  }
}

/// DS4 (ADM-07/08): the Excel and PDF downloads of a report (FT4). [path] is the report's
/// path without the suffix, for example "/reports/defaulters"; [query] is added to both.
class ExportButtons extends ConsumerWidget {
  const ExportButtons({super.key, required this.path, required this.name, this.query = ''});
  final String path;
  final String name;
  final String query;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final q = query.isEmpty ? '' : '?$query';
    return Row(mainAxisSize: MainAxisSize.min, children: [
      IconButton(
        tooltip: 'Download Excel',
        icon: const Icon(Icons.table_view_outlined),
        onPressed: () => exportFile(context, ref, '$path/export$q', '$name.xlsx'),
      ),
      IconButton(
        tooltip: 'Download PDF',
        icon: const Icon(Icons.picture_as_pdf_outlined),
        onPressed: () => exportFile(context, ref, '$path/pdf$q', '$name.pdf'),
      ),
    ]);
  }
}
