import 'dart:typed_data';

import 'package:dio/dio.dart';

import 'api_error.dart';

/// Uploads [bytes] straight to storage with a short-lived signed link.
/// Uses a bare Dio: the link is already signed and must not carry our login token.
Future<void> putToPresignedUrl(String url, Uint8List bytes, String contentType) async {
  try {
    await Dio().put<void>(
      url,
      data: bytes,
      options: Options(headers: {
        Headers.contentTypeHeader: contentType,
        Headers.contentLengthHeader: bytes.length,
      }),
    );
  } on DioException {
    throw const ApiError('Could not upload the file. Please try again.');
  }
}
