import 'dart:io';
import 'dart:typed_data';

import 'package:open_filex/open_filex.dart';
import 'package:path_provider/path_provider.dart';

import 'api_error.dart';

const pdfMime = 'application/pdf';
const xlsxMime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

/// Saves [bytes] in the app's temporary folder and opens them in another app.
/// Returns the saved path.
Future<String> saveAndOpenFile(Uint8List bytes, String filename, String mime) async {
  final dir = await getTemporaryDirectory();
  final safe = filename.replaceAll(RegExp(r'[^A-Za-z0-9._-]'), '_');
  final file = File('${dir.path}/$safe');
  await file.writeAsBytes(bytes, flush: true);
  final result = await OpenFilex.open(file.path, type: mime);
  if (result.type != ResultType.done) {
    throw ApiError(mime == pdfMime
        ? 'No app on this phone can open PDF files.'
        : 'No app on this phone can open this file. Install a spreadsheet app and try again.');
  }
  return file.path;
}

Future<String> saveAndOpenPdf(Uint8List bytes, String filename) => saveAndOpenFile(bytes, filename, pdfMime);
