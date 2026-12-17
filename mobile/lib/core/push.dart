import 'dart:async';

import 'package:dio/dio.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'providers.dart';

/// Firebase project settings, passed at build time with --dart-define (they are identifiers, not
/// secrets). When any is missing the app simply runs without push notifications.
class PushConfig {
  const PushConfig._();
  static const apiKey = String.fromEnvironment('FIREBASE_API_KEY');
  static const appId = String.fromEnvironment('FIREBASE_APP_ID');
  static const senderId = String.fromEnvironment('FIREBASE_SENDER_ID');
  static const projectId = String.fromEnvironment('FIREBASE_PROJECT_ID');

  static bool get isConfigured => [apiKey, appId, senderId, projectId].every((v) => v.isNotEmpty);
}

/// Initialises Firebase from [PushConfig] once. False when the build has no Firebase settings or
/// initialisation fails; callers then run without Firebase features.
Future<bool> ensureFirebaseInitialized() async {
  if (!PushConfig.isConfigured) return false;
  try {
    if (Firebase.apps.isEmpty) {
      await Firebase.initializeApp(
        options: const FirebaseOptions(
          apiKey: PushConfig.apiKey,
          appId: PushConfig.appId,
          messagingSenderId: PushConfig.senderId,
          projectId: PushConfig.projectId,
        ),
      );
    }
    return true;
  } catch (_) {
    return false;
  }
}

/// The Firebase side, behind an interface so the registration logic can be tested without it.
abstract class PushGateway {
  /// Initialises Firebase and asks for permission. False means push is unavailable on this phone.
  Future<bool> start();
  Future<String?> token();
  Stream<String> get tokenRefreshes;
  Stream<Object?> get foregroundMessages;

  /// The link of the push whose tap started the app, if any. Firebase gives it once.
  Future<String?> launchLink();

  /// Links of pushes tapped while the app was in the background.
  Stream<String?> get openedLinks;
  Future<void> deleteToken();
}

class FirebaseGateway implements PushGateway {
  bool _ready = false;

  @override
  Future<bool> start() async {
    if (!await ensureFirebaseInitialized()) return false;
    try {
      final settings = await FirebaseMessaging.instance.requestPermission();
      if (settings.authorizationStatus == AuthorizationStatus.denied) return false;
      _ready = true;
      return true;
    } catch (_) {
      return false;
    }
  }

  @override
  Future<String?> token() async {
    try {
      // The replacement register()/onRegistered yields a Firebase Installation
      // ID, not the FCM registration token the backend's PushService sends to.
      // Keep the token API until the server moves to installation IDs.
      // ignore: deprecated_member_use
      return await FirebaseMessaging.instance.getToken();
    } catch (_) {
      return null;
    }
  }

  @override
  // ignore: deprecated_member_use
  Stream<String> get tokenRefreshes => FirebaseMessaging.instance.onTokenRefresh;

  @override
  Stream<Object?> get foregroundMessages => FirebaseMessaging.onMessage;

  @override
  Future<String?> launchLink() async {
    try {
      return _link(await FirebaseMessaging.instance.getInitialMessage());
    } catch (_) {
      return null;
    }
  }

  @override
  Stream<String?> get openedLinks => FirebaseMessaging.onMessageOpenedApp.map(_link);

  static String? _link(RemoteMessage? message) => message?.data['link']?.toString();

  @override
  Future<void> deleteToken() async {
    if (!_ready) return;
    try {
      // ignore: deprecated_member_use
      await FirebaseMessaging.instance.deleteToken();
    } catch (_) {
      // Nothing to clean up if Firebase is unreachable.
    }
  }
}

/// The server side of device registration.
abstract class PushApi {
  Future<void> register(String token);
  Future<void> unregister(String token);
}

class DioPushApi implements PushApi {
  DioPushApi(this._dio);
  final Dio _dio;

  @override
  Future<void> register(String token) =>
      _dio.post<void>('/devices', data: {'token': token, 'platform': 'ANDROID'});

  @override
  Future<void> unregister(String token) => _dio.delete<void>('/devices', data: {'token': token});
}

/// Registers this phone for push while someone is signed in, and un-registers it on sign-out so the
/// next person to use the phone does not receive the previous user's notifications.
/// Every failure is swallowed: push is a convenience and must never break sign-in or sign-out.
class PushRegistrar {
  PushRegistrar({required this.gateway, required this.api});
  final PushGateway gateway;
  final PushApi api;

  String? _token;
  StreamSubscription<String>? _refreshes;
  StreamSubscription<Object?>? _messages;
  StreamSubscription<String?>? _opened;

  Future<void> start({
    required void Function() onForegroundMessage,
    required void Function(String link) onOpenLink,
  }) async {
    await _cancelListeners();
    if (!await gateway.start()) return;
    void open(String? link) {
      if (link != null && link.isNotEmpty) onOpenLink(link);
    }

    // Before the server call below, so a tap opens its screen without waiting for the network.
    _opened = gateway.openedLinks.listen(open);
    open(await gateway.launchLink());
    final token = await gateway.token();
    if (token != null) await _register(token);
    _refreshes = gateway.tokenRefreshes.listen(_register);
    _messages = gateway.foregroundMessages.listen((_) => onForegroundMessage());
  }

  Future<void> _register(String token) async {
    _token = token;
    try {
      await api.register(token);
    } catch (_) {
      // Retried at the next sign-in or token refresh.
    }
  }

  /// [tellServer] is false when the server has already forgotten this user (account deletion).
  Future<void> stop({bool tellServer = true}) async {
    await _cancelListeners();
    final token = _token;
    _token = null;
    if (token != null && tellServer) {
      try {
        await api.unregister(token).timeout(const Duration(seconds: 3));
      } catch (_) {
        // The next sign-in on this phone moves the token to its new owner anyway.
      }
    }
    await gateway.deleteToken();
  }

  Future<void> _cancelListeners() async {
    await _refreshes?.cancel();
    await _messages?.cancel();
    await _opened?.cancel();
    _opened = null;
    _refreshes = null;
    _messages = null;
  }
}

/// The link of a tapped push that has not been opened yet. The router opens it and clears it.
final pushLinkProvider = StateProvider<String?>((ref) => null);

final pushRegistrarProvider = Provider<PushRegistrar>(
  (ref) => PushRegistrar(gateway: FirebaseGateway(), api: DioPushApi(ref.watch(apiClientProvider).dio)),
);
