import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import 'helpdesk_repository.dart';

const maxPhotoBytes = 5 * 1024 * 1024;

/// The content types the server accepts for photos. Null means not supported.
String? contentTypeFor(String fileName) {
  final dot = fileName.lastIndexOf('.');
  if (dot < 0) return null;
  switch (fileName.substring(dot + 1).toLowerCase()) {
    case 'jpg':
    case 'jpeg':
      return 'image/jpeg';
    case 'png':
      return 'image/png';
    case 'webp':
      return 'image/webp';
  }
  return null;
}

class PickedPhoto {
  const PickedPhoto({required this.name, required this.contentType, required this.bytes});
  final String name;
  final String contentType;
  final Uint8List bytes;
}

/// Picks a photo and uploads it straight to storage with a short-lived link.
class AttachmentUploader {
  AttachmentUploader(this._repo);
  final HelpdeskRepository _repo;

  /// Returns null if the user backs out. Throws [ApiError] for a photo the server would refuse.
  Future<PickedPhoto?> pickPhoto() async {
    final file = await FilePicker.pickFile(type: FileType.image);
    if (file == null) return null;
    final type = contentTypeFor(file.name);
    if (type == null) throw const ApiError('Please choose a JPG, PNG or WebP photo.');
    final bytes = await file.readAsBytes();
    if (bytes.isEmpty) throw const ApiError('That photo is empty.');
    if (bytes.length > maxPhotoBytes) throw const ApiError('That photo is larger than 5 MB.');
    return PickedPhoto(name: file.name, contentType: type, bytes: bytes);
  }

  /// Uploads [photo] and returns the storage key to send with the complaint.
  Future<String> upload(PickedPhoto photo) async {
    final target = await _repo.uploadTarget(photo.name, photo.contentType, photo.bytes.length);
    try {
      // A bare Dio: the link is already signed, and must not carry our login token.
      await Dio().put<void>(
        target.url,
        data: photo.bytes,
        options: Options(headers: {
          Headers.contentTypeHeader: photo.contentType,
          Headers.contentLengthHeader: photo.bytes.length,
        }),
      );
    } on DioException {
      throw const ApiError('Could not upload the photo. Please try again.');
    }
    return target.s3Key;
  }
}

final attachmentUploaderProvider =
    Provider<AttachmentUploader>((ref) => AttachmentUploader(ref.watch(helpdeskRepositoryProvider)));
