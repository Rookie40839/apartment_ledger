import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/api_error.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';
import '../../shared/segmented_tabs.dart';
import 'meeting_widgets.dart';


class MeetingsTab extends ConsumerStatefulWidget {
  const MeetingsTab({super.key});

  @override
  ConsumerState<MeetingsTab> createState() => _MeetingsTabState();
}

class _MeetingsTabState extends ConsumerState<MeetingsTab> {
  bool _past = false;

  @override
  Widget build(BuildContext context) {
    final role = roleOf(ref);
    final manage = role?.canManageCommunity ?? false;
    return Scaffold(
      floatingActionButton: manage
          ? DarkPillFab(
              onPressed: () => _schedule(context, ref),
              label: 'Schedule meeting',
            )
          : null,
      body: AsyncBody<List<Meeting>>(
        value: ref.watch(meetingsProvider),
        onRetry: () => ref.invalidate(meetingsProvider),
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(meetingsProvider);
            await ref.read(meetingsProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 88),
            children: staggered([
              ...communityHeader(
                  title: 'Meetings', subtitle: 'Upcoming meetings, RSVPs and past minutes.', screen: 'COMMUNITY'),
              SegmentedTabs<bool>(
                segments: const [(false, 'Upcoming'), (true, 'Past')],
                selected: _past,
                onChanged: (v) => setState(() => _past = v),
              ),
              const SizedBox(height: 14),
              if (list.where((m) => m.isUpcoming(DateTime.now()) != _past).isEmpty)
                Padding(
                  padding: const EdgeInsets.only(top: 60),
                  child: Center(child: Text(_past ? 'No past meetings.' : 'No meetings scheduled.')),
                )
              else
                for (final m in list.where((m) => m.isUpcoming(DateTime.now()) != _past))
                  _MeetingCard(meeting: m, canRsvp: role == AppRole.resident, canManage: manage),
            ]),
          ),
        ),
      ),
    );
  }
}

/// Schedules a meeting, or changes [existing].
Future<void> _schedule(BuildContext context, WidgetRef ref, [Meeting? existing]) async {
  final v = await promptFields(context,
      title: existing == null ? 'Schedule meeting' : 'Change meeting',
      labels: const ['Title', 'Venue', 'Agenda'],
      maxLines: const [1, 1, 4],
      initial: existing == null ? const [] : [existing.title, existing.venue ?? '', existing.agenda ?? ''],
      confirm: 'Next');
  if (v == null || !context.mounted) return;
  final messenger = ScaffoldMessenger.of(context);
  if (v[0].isEmpty) {
    messenger.showSnackBar(const SnackBar(content: Text('A title is required.')));
    return;
  }
  final now = DateTime.now();
  final before = existing?.scheduledAt.toLocal();
  final first = before ?? now.add(const Duration(days: 1));
  final year = now.add(const Duration(days: 365));
  final date = await showDatePicker(
      context: context, initialDate: first, firstDate: now, lastDate: first.isAfter(year) ? first : year);
  if (date == null || !context.mounted) return;
  final time = await showTimePicker(
      context: context, initialTime: before == null ? const TimeOfDay(hour: 18, minute: 0) : TimeOfDay.fromDateTime(before));
  if (time == null || !context.mounted) return;
  final at = DateTime(date.year, date.month, date.day, time.hour, time.minute);
  if (!at.isAfter(DateTime.now())) {
    messenger.showSnackBar(const SnackBar(content: Text('Choose a time in the future.')));
    return;
  }
  final repo = ref.read(communityRepositoryProvider);
  final venue = v[1].isEmpty ? null : v[1];
  final agenda = v[2].isEmpty ? null : v[2];
  final ok = await runWithToast(
    context,
    () => existing == null
        ? repo.scheduleMeeting(title: v[0], at: at, venue: venue, agenda: agenda)
        : repo.updateMeeting(existing.id, title: v[0], at: at, venue: venue, agenda: agenda),
  );
  if (ok) ref.invalidate(meetingsProvider);
}

class _MeetingCard extends ConsumerWidget {
  const _MeetingCard({required this.meeting, required this.canRsvp, required this.canManage});
  final Meeting meeting;
  final bool canRsvp;
  final bool canManage;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final upcoming = meeting.isUpcoming(DateTime.now());
    final mine = canRsvp && upcoming ? ref.watch(myRsvpProvider(meeting.id)).valueOrNull : null;
    return AppCard(
      margin: const EdgeInsets.only(bottom: 12),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Expanded(
            child: Text(
                DateFormat('EEE d MMM · h:mm a').format(meeting.scheduledAt.toLocal()).toUpperCase(),
                style: kMonoLabel.copyWith(color: AppColors.forest, fontSize: 10.5)),
          ),
          if (upcoming) CountdownPill(at: meeting.scheduledAt.toLocal()),
          if (!upcoming) const StatusPill('Past', dot: false),
        ]),
        const SizedBox(height: 8),
        Text(meeting.title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, height: 1.25)),
        if (meeting.venue != null && meeting.venue!.isNotEmpty) ...[
          const SizedBox(height: 8),
          Row(children: [
            const Icon(LucideIcons.mapPin, size: 15, color: AppColors.textMuted),
            const SizedBox(width: 6),
            Expanded(child: Text(meeting.venue!, style: const TextStyle(fontSize: 13, color: AppColors.textMuted))),
          ]),
        ],
        if (meeting.agenda != null && meeting.agenda!.isNotEmpty) ...[
          const SizedBox(height: 6),
          Text('Agenda: ${meeting.agenda!}', style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted, height: 1.4)),
        ],
        if (canRsvp && upcoming) ...[
          const SizedBox(height: 12),
          RsvpSegments(selected: mine, onChanged: (v) => _rsvp(context, ref, v)),
          if (mine != null) ...[
            const SizedBox(height: 8),
            Text("You're marked: ${rsvpLabel(mine)}",
                style: const TextStyle(fontSize: 12.5, color: AppColors.action, fontWeight: FontWeight.w600)),
          ],
        ],
        if (meeting.hasMinutes || canManage) ...[
          const SizedBox(height: 10),
          Wrap(spacing: 8, children: [
            if (meeting.hasMinutes)
              OutlinedButton.icon(
                icon: const Icon(LucideIcons.fileText, size: 16),
                label: const Text('View minutes'),
                onPressed: () => _openMinutes(context, ref),
              ),
            if (canManage && upcoming) ...[
              TextButton.icon(
                icon: const Icon(LucideIcons.pencil, size: 16),
                label: const Text('Change'),
                onPressed: () => _schedule(context, ref, meeting),
              ),
              TextButton.icon(
                icon: const Icon(LucideIcons.x, size: 16),
                label: const Text('Cancel meeting'),
                onPressed: () => _cancel(context, ref),
              ),
            ],
            if (canManage)
              TextButton.icon(
                icon: const Icon(LucideIcons.upload, size: 16),
                label: Text(meeting.hasMinutes ? 'Replace minutes' : 'Upload minutes'),
                onPressed: () => _uploadMinutes(context, ref),
              ),
          ]),
        ],
      ]),
    );
  }

  Future<void> _cancel(BuildContext context, WidgetRef ref) async {
    final sure = await confirmAction(context,
        title: 'Cancel this meeting?',
        text: 'It is removed from the list and residents are told.',
        confirm: 'Cancel meeting',
        keep: 'Keep it');
    if (!sure || !context.mounted) return;
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).cancelMeeting(meeting.id));
    if (ok) ref.invalidate(meetingsProvider);
  }

  Future<void> _openMinutes(BuildContext context, WidgetRef ref) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final url = await ref.read(communityRepositoryProvider).minutesUrl(meeting.id);
      final launched = await launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication);
      if (!launched) messenger.showSnackBar(const SnackBar(content: Text('No app could open the minutes.')));
    } on ApiError catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _uploadMinutes(BuildContext context, WidgetRef ref) async {
    final messenger = ScaffoldMessenger.of(context);
    final file = await FilePicker.pickFile(type: FileType.custom, allowedExtensions: const ['pdf']);
    if (file == null || !context.mounted) return;
    final bytes = await file.readAsBytes();
    final error = minutesFileError(file.name, bytes.length);
    if (error != null) {
      messenger.showSnackBar(SnackBar(content: Text(error)));
      return;
    }
    if (!context.mounted) return;
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).uploadMinutes(meeting.id, bytes));
    if (ok) {
      ref.invalidate(meetingsProvider);
      messenger.showSnackBar(const SnackBar(content: Text('Minutes uploaded.')));
    }
  }

  Future<void> _rsvp(BuildContext context, WidgetRef ref, String answer) async {
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).rsvp(meeting.id, answer));
    if (ok) ref.invalidate(myRsvpProvider(meeting.id));
  }
}
