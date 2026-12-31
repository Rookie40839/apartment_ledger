import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/api_error.dart';
import '../../core/json.dart';
import '../../core/providers.dart';
import '../../core/storage_upload.dart';
import '../auth/session_provider.dart';

DateTime _time(Map<String, dynamic> j, String key) {
  final t = DateTime.tryParse(jsonStr(j, key));
  if (t == null) throw FormatException('Invalid "$key"');
  return t;
}

class Notice {
  const Notice({required this.id, required this.title, required this.body, required this.urgent, this.createdAt});
  final String id;
  final String title;
  final String body;
  final bool urgent;
  final DateTime? createdAt;

  factory Notice.fromJson(Map<String, dynamic> j) => Notice(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        body: jsonStr(j, 'body'),
        urgent: jsonBool(j, 'urgent', alt: 'isUrgent'),
        createdAt: DateTime.tryParse(jsonStrOrNull(j, 'createdAt') ?? ''),
      );
}

class Meeting {
  const Meeting({
    required this.id,
    required this.title,
    required this.scheduledAt,
    this.venue,
    this.agenda,
    this.hasMinutes = false,
  });
  final String id;
  final String title;
  final DateTime scheduledAt;
  final String? venue;
  final String? agenda;
  final bool hasMinutes; // FT3: a minutes PDF is attached

  bool isUpcoming(DateTime now) => scheduledAt.isAfter(now);

  factory Meeting.fromJson(Map<String, dynamic> j) => Meeting(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        scheduledAt: _time(j, 'scheduledAt'),
        venue: jsonStrOrNull(j, 'venue'),
        agenda: jsonStrOrNull(j, 'agenda'),
        hasMinutes: jsonBool(j, 'hasMinutes'),
      );
}

/// Minutes are a PDF up to 10 MB (the server checks the same).
const minutesMaxBytes = 10 * 1024 * 1024;

/// Checks a picked minutes file. Returns the error to show, or null.
String? minutesFileError(String name, int sizeBytes) {
  if (!name.toLowerCase().endsWith('.pdf')) return 'Choose a PDF file.';
  if (sizeBytes <= 0 || sizeBytes > minutesMaxBytes) return 'The PDF must be between 1 byte and 10 MB.';
  return null;
}

class MeetingRsvp {
  const MeetingRsvp({required this.residentId, required this.response});
  final String residentId;
  final String response;

  factory MeetingRsvp.fromJson(Map<String, dynamic> j) =>
      MeetingRsvp(residentId: jsonStr(j, 'residentId'), response: jsonStr(j, 'response'));
}

class Discussion {
  const Discussion({
    required this.id,
    required this.title,
    required this.body,
    required this.pinned,
    required this.closed,
    this.authorType,
    this.createdAt,
  });
  final String id;
  final String title;
  final String body;
  final bool pinned;
  final bool closed;
  final String? authorType;
  final DateTime? createdAt;

  factory Discussion.fromJson(Map<String, dynamic> j) => Discussion(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        body: jsonStr(j, 'body'),
        pinned: jsonBool(j, 'pinned', alt: 'isPinned'),
        closed: jsonBool(j, 'closed', alt: 'isClosed'),
        authorType: jsonStrOrNull(j, 'authorType'),
        createdAt: DateTime.tryParse(jsonStrOrNull(j, 'createdAt') ?? ''),
      );
}

class DiscussionReply {
  const DiscussionReply({required this.id, required this.body, this.authorType, this.createdAt});
  final String id;
  final String body;
  final String? authorType;
  final DateTime? createdAt;

  factory DiscussionReply.fromJson(Map<String, dynamic> j) => DiscussionReply(
        id: jsonStr(j, 'id'),
        body: jsonStr(j, 'body'),
        authorType: jsonStrOrNull(j, 'authorType'),
        createdAt: DateTime.tryParse(jsonStrOrNull(j, 'createdAt') ?? ''),
      );
}

class PollOption {
  const PollOption({required this.id, required this.text, this.votes});
  final String id;
  final String text;
  final int? votes; // null while results are hidden from this resident

  factory PollOption.fromJson(Map<String, dynamic> j) => PollOption(
        id: jsonStr(j, 'id'),
        text: jsonStr(j, 'text'),
        votes: j['votes'] is int ? j['votes'] as int : null,
      );
}

class Poll {
  const Poll({
    required this.id,
    required this.title,
    required this.open,
    required this.hasVoted,
    required this.options,
    this.description,
    this.expiresAt,
    this.totalVotes,
  });
  final String id;
  final String title;
  final String? description;
  final bool open;
  final bool hasVoted;
  final DateTime? expiresAt;
  final int? totalVotes; // null while results are hidden
  final List<PollOption> options;

  /// Results are shown once the server sends counts.
  bool get showResults => totalVotes != null;

  factory Poll.fromJson(Map<String, dynamic> j) => Poll(
        id: jsonStr(j, 'id'),
        title: jsonStr(j, 'title'),
        description: jsonStrOrNull(j, 'description'),
        open: jsonBool(j, 'open'),
        hasVoted: jsonBool(j, 'hasVoted'),
        expiresAt: DateTime.tryParse(jsonStrOrNull(j, 'expiresAt') ?? ''),
        totalVotes: j['totalVotes'] is int ? j['totalVotes'] as int : null,
        options: [for (final o in (j['options'] as List<dynamic>)) PollOption.fromJson(o as Map<String, dynamic>)],
      );
}

abstract class CommunityRepository {
  Future<List<Notice>> notices();
  Future<void> acknowledge(String noticeId);
  Future<void> createNotice({required String title, required String body, required bool urgent});
  Future<void> archiveNotice(String noticeId);

  Future<List<Meeting>> meetings();
  Future<List<MeetingRsvp>> rsvps(String meetingId);
  Future<void> rsvp(String meetingId, String response);
  Future<void> scheduleMeeting({required String title, required DateTime at, String? venue, String? agenda});

  /// Changes a meeting that has not happened yet. A new time clears the residents' replies.
  Future<void> updateMeeting(String meetingId, {required String title, required DateTime at, String? venue, String? agenda});

  /// Cancels a meeting that has not happened yet; residents are told.
  Future<void> cancelMeeting(String meetingId);

  /// FT3: uploads the minutes PDF and attaches it to the meeting (admins only).
  Future<void> uploadMinutes(String meetingId, Uint8List pdf);

  /// FT3: a short-lived link to the meeting's minutes PDF.
  Future<String> minutesUrl(String meetingId);

  Future<List<Poll>> polls();
  Future<void> createPoll({required String title, String? description, DateTime? expiresAt, required List<String> options});
  Future<void> closePoll(String pollId);
  Future<void> removePoll(String pollId);
  Future<void> vote(String pollId, String optionId);

  Future<List<Discussion>> discussions();
  Future<List<DiscussionReply>> replies(String discussionId);
  Future<void> createDiscussion({required String title, required String body});
  Future<void> reply(String discussionId, String body);
  Future<void> togglePin(String discussionId);
  Future<void> toggleClose(String discussionId);
  Future<void> removeDiscussion(String discussionId);

  /// Tells the society's admins about a post. [replyId] is null when the discussion itself is reported.
  Future<void> report(String discussionId, {String? replyId, required String reason});
  Future<void> removeReply(String discussionId, String replyId);
}

class DioCommunityRepository implements CommunityRepository {
  DioCommunityRepository(this._dio);
  final Dio _dio;
  static const _base = '/community';

  Future<T> _run<T>(Future<T> Function() call) async {
    try {
      return await call();
    } on DioException catch (e) {
      throw ApiError.fromDio(e);
    } on FormatException {
      throw const ApiError('The server sent an unexpected response. Please try again.');
    }
  }

  Future<List<T>> _list<T>(String path, T Function(Map<String, dynamic>) parse) => _run(() async {
        final res = await _dio.get<List<dynamic>>('$_base$path');
        return [for (final item in res.data!) parse(item as Map<String, dynamic>)];
      });

  Future<void> _post(String path, [Object? body]) => _run(() => _dio.post<void>('$_base$path', data: body));

  @override
  Future<List<Notice>> notices() => _list('/notices', Notice.fromJson);
  @override
  Future<void> acknowledge(String id) => _post('/notices/$id/acknowledge');
  @override
  Future<void> createNotice({required String title, required String body, required bool urgent}) =>
      _post('/admin/notices', {'title': title, 'body': body, 'urgent': urgent});
  @override
  Future<void> archiveNotice(String id) => _run(() => _dio.delete<void>('$_base/admin/notices/$id'));

  @override
  Future<List<Meeting>> meetings() => _list('/meetings', Meeting.fromJson);
  @override
  Future<List<MeetingRsvp>> rsvps(String id) => _list('/meetings/$id/rsvps', MeetingRsvp.fromJson);
  @override
  Future<void> rsvp(String id, String response) => _post('/resident/meetings/$id/rsvp', {'response': response});
  @override
  Future<void> scheduleMeeting({required String title, required DateTime at, String? venue, String? agenda}) =>
      _post('/admin/meetings', _meetingBody(title, at, venue, agenda));

  static Map<String, dynamic> _meetingBody(String title, DateTime at, String? venue, String? agenda) =>
      {'title': title, 'scheduledAt': at.toUtc().toIso8601String(), 'venue': venue, 'agenda': agenda};

  @override
  Future<void> updateMeeting(String id, {required String title, required DateTime at, String? venue, String? agenda}) =>
      _run(() => _dio.put<void>('$_base/admin/meetings/$id', data: _meetingBody(title, at, venue, agenda)));
  @override
  Future<void> cancelMeeting(String id) => _run(() => _dio.delete<void>('$_base/admin/meetings/$id'));

  @override
  Future<void> uploadMinutes(String meetingId, Uint8List pdf) => _run(() async {
        final res = await _dio.post<Map<String, dynamic>>('$_base/admin/meetings/$meetingId/minutes-upload-url',
            data: {'contentType': 'application/pdf', 'sizeBytes': pdf.length});
        final url = res.data?['url'];
        final key = res.data?['s3Key'];
        if (url is! String || key is! String) throw const FormatException('upload link');
        await putToPresignedUrl(url, pdf, 'application/pdf');
        await _dio.post<void>('$_base/admin/meetings/$meetingId/minutes', data: {'s3Key': key});
      });

  @override
  Future<String> minutesUrl(String meetingId) => _run(() async {
        final res = await _dio.get<Map<String, dynamic>>('$_base/meetings/$meetingId/minutes-url');
        final url = res.data?['url'];
        if (url is! String || url.isEmpty) throw const FormatException('minutes link');
        return url;
      });

  @override
  Future<List<Poll>> polls() => _list('/polls', Poll.fromJson);
  @override
  Future<void> createPoll({required String title, String? description, DateTime? expiresAt, required List<String> options}) =>
      _post('/admin/polls', {
        'title': title,
        'description': description,
        'expiresAt': expiresAt?.toUtc().toIso8601String(),
        'options': options,
      });
  @override
  Future<void> closePoll(String id) => _post('/admin/polls/$id/close');
  @override
  Future<void> removePoll(String id) => _run(() => _dio.delete<void>('$_base/admin/polls/$id'));
  @override
  Future<void> vote(String pollId, String optionId) => _post('/resident/polls/$pollId/vote', {'optionId': optionId});

  @override
  Future<List<Discussion>> discussions() => _list('/discussions', Discussion.fromJson);
  @override
  Future<List<DiscussionReply>> replies(String id) => _list('/discussions/$id/replies', DiscussionReply.fromJson);
  @override
  Future<void> createDiscussion({required String title, required String body}) =>
      _post('/discussions', {'title': title, 'body': body});
  @override
  Future<void> reply(String id, String body) => _post('/discussions/$id/replies', {'body': body});
  @override
  Future<void> togglePin(String id) => _post('/admin/discussions/$id/pin');
  @override
  Future<void> toggleClose(String id) => _post('/admin/discussions/$id/close');
  @override
  Future<void> removeDiscussion(String id) => _run(() => _dio.delete<void>('$_base/admin/discussions/$id'));
  @override
  Future<void> report(String id, {String? replyId, required String reason}) =>
      _post('/discussions/$id/report', {'replyId': replyId, 'reason': reason});
  @override
  Future<void> removeReply(String id, String replyId) =>
      _run(() => _dio.delete<void>('$_base/admin/discussions/$id/replies/$replyId'));
}

final communityRepositoryProvider =
    Provider<CommunityRepository>((ref) => DioCommunityRepository(ref.watch(apiClientProvider).dio));

final noticesProvider =
    FutureProvider.autoDispose<List<Notice>>((ref) => ref.watch(communityRepositoryProvider).notices());
final meetingsProvider =
    FutureProvider.autoDispose<List<Meeting>>((ref) => ref.watch(communityRepositoryProvider).meetings());
final pollsProvider =
    FutureProvider.autoDispose<List<Poll>>((ref) => ref.watch(communityRepositoryProvider).polls());
final discussionsProvider =
    FutureProvider.autoDispose<List<Discussion>>((ref) => ref.watch(communityRepositoryProvider).discussions());
final repliesProvider = FutureProvider.autoDispose.family<List<DiscussionReply>, String>(
    (ref, id) => ref.watch(communityRepositoryProvider).replies(id));

/// This resident's answer for a meeting, or null if they have not answered.
final myRsvpProvider = FutureProvider.autoDispose.family<String?, String>((ref, meetingId) async {
  final me = ref.watch(sessionProvider).valueOrNull?.userId;
  if (me == null) return null;
  final all = await ref.watch(communityRepositoryProvider).rsvps(meetingId);
  for (final r in all) {
    if (r.residentId == me) return r.response;
  }
  return null;
});

/// Notices acknowledged in this app session (the server does not say which ones are mine).
final acknowledgedNoticesProvider = StateProvider<Set<String>>((ref) => <String>{});
