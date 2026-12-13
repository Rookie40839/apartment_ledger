import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';

/// Screens that never show ads (the server refuses them too): money, sign-up, codes, deletion.
const adFreeScreens = {'PAYMENT', 'RECEIPT', 'REGISTRATION', 'OTP', 'DELETE_ACCOUNT'};

/// DS2: a house ad from GET /ads.
class HouseAd {
  const HouseAd({required this.id, required this.title, required this.linkUrl, this.body, this.imageUrl});

  final String id;
  final String title;
  final String? body;
  final String? imageUrl;
  final String linkUrl;

  factory HouseAd.fromJson(Map<String, dynamic> j) => HouseAd(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        body: jsonStrOrNull(j, 'body'),
        imageUrl: jsonStrOrNull(j, 'imageUrl'),
        linkUrl: jsonStr(j, 'linkUrl'),
      );

  /// The link, only if it is an absolute https address; anything else is never opened.
  Uri? get safeLink {
    final uri = Uri.tryParse(linkUrl);
    return (uri != null && uri.scheme == 'https' && uri.host.isNotEmpty) ? uri : null;
  }
}

abstract class AdsRepository {
  /// One ad for [placement] ("TOP" or "BOTTOM") on [screen], or null when there is none.
  Future<HouseAd?> fetch(String placement, String screen);
}

class DioAdsRepository implements AdsRepository {
  DioAdsRepository(this._dio);
  final Dio _dio;

  @override
  Future<HouseAd?> fetch(String placement, String screen) async {
    try {
      final res = await _dio.get<Map<String, dynamic>>('/ads', queryParameters: {'placement': placement, 'screen': screen});
      if (res.statusCode == 204 || res.data == null) return null;
      return HouseAd.fromJson(res.data!);
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response.');
    }
  }
}

final adsRepositoryProvider = Provider<AdsRepository>((ref) => DioAdsRepository(ref.watch(apiClientProvider).dio));

/// Keyed by (placement, screen). Ad-free screens never ask the server.
final adProvider = FutureProvider.autoDispose.family<HouseAd?, (String, String)>((ref, key) async {
  final (placement, screen) = key;
  if (adFreeScreens.contains(screen.toUpperCase())) return null;
  return ref.watch(adsRepositoryProvider).fetch(placement, screen);
});
