import 'dart:io';
import 'dart:typed_data';

import 'package:open_filex/open_filex.dart';
import 'package:path_provider/path_provider.dart';

import 'api_error.dart';

/// Saves PDF [bytes] in the app's temporary folder and opens them in a PDF viewer.
/// Returns the saved path.
Future<String> saveAndOpenPdf(Uint8List bytes, String filename) async {
  final dir = await getTemporaryDirectory();
  final safe = filename.replaceAll(RegExp(r'[^A-Za-z0-9._-]'), '_');
  final file = File('${dir.path}/$safe');
  await file.writeAsBytes(bytes, flush: true);
  final result = await OpenFilex.open(file.path, type: 'application/pdf');
  if (result.type != ResultType.done) {
    throw const ApiError('No app on this phone can open PDF files.');
  }
  return file.path;
}
