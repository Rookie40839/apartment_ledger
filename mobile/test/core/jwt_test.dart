import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:apartment_ledger/core/jwt.dart';

String _token(Map<String, dynamic> payload) {
  String enc(Object o) => base64Url.encode(utf8.encode(jsonEncode(o))).replaceAll('=', '');
  return '${enc({'alg': 'HS256'})}.${enc(payload)}.sig';
}

void main() {
  test('reads the subject claim', () {
    expect(jwtSubject(_token({'sub': 'user-1', 'role': 'RESIDENT'})), 'user-1');
  });

  test('returns null for anything that is not a token with a subject', () {
    expect(jwtSubject('not-a-token'), isNull);
    expect(jwtSubject('a.b.c'), isNull);
    expect(jwtSubject(_token({'role': 'RESIDENT'})), isNull);
    expect(jwtSubject(''), isNull);
  });
}
