import 'dart:convert';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// The signed-in session as the backend's TokenResponse describes it.
class Tokens {
  const Tokens({
    required this.access,
    required this.refresh,
    required this.role,
    required this.userType,
    this.societyId,
  });

  final String access;
  final String refresh;
  final String role;
  final String userType;
  final String? societyId;

  factory Tokens.fromJson(Map<String, dynamic> json) => Tokens(
        access: json['accessToken'] as String,
        refresh: json['refreshToken'] as String,
        role: (json['role'] ?? '') as String,
        userType: (json['userType'] ?? '') as String,
        societyId: json['societyId'] as String?,
      );

  Map<String, dynamic> toJson() => {
        'accessToken': access,
        'refreshToken': refresh,
        'role': role,
        'userType': userType,
        'societyId': societyId,
      };
}

abstract class TokenStore {
  Future<Tokens?> read();
  Future<void> save(Tokens tokens);
  Future<void> clear();
}

/// Keeps the session in the platform's encrypted storage.
class SecureTokenStore implements TokenStore {
  SecureTokenStore([FlutterSecureStorage? storage])
      : _storage = storage ?? const FlutterSecureStorage();

  static const _key = 'session';
  final FlutterSecureStorage _storage;

  @override
  Future<Tokens?> read() async {
    final raw = await _storage.read(key: _key);
    if (raw == null) return null;
    try {
      return Tokens.fromJson(jsonDecode(raw) as Map<String, dynamic>);
    } catch (_) {
      await clear(); // corrupt entry: start signed out instead of crashing
      return null;
    }
  }

  @override
  Future<void> save(Tokens tokens) =>
      _storage.write(key: _key, value: jsonEncode(tokens.toJson()));

  @override
  Future<void> clear() => _storage.delete(key: _key);
}
