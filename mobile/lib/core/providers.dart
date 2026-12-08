import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'api_client.dart';
import 'api_config.dart';
import 'token_store.dart';

final tokenStoreProvider = Provider<TokenStore>((ref) => SecureTokenStore());

final apiConfigProvider = Provider<ApiConfig>((ref) => ApiConfig());

/// Bumped by [ApiClient] when the server rejects the refresh token.
/// The session notifier listens and signs the user out.
final sessionExpiredProvider = StateProvider<int>((ref) => 0);

final apiClientProvider = Provider<ApiClient>((ref) {
  return ApiClient(
    tokenStore: ref.watch(tokenStoreProvider),
    config: ref.watch(apiConfigProvider),
    onSessionExpired: () => ref.read(sessionExpiredProvider.notifier).state++,
  );
});
