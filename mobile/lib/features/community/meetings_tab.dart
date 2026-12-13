import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import 'community_repository.dart';
import 'community_screen.dart';

const _answers = [('ATTENDING', 'Going'), ('MAYBE', 'Maybe'), ('NOT_ATTENDING', "Can't go")];

class MeetingsTab extends ConsumerWidget {
  const MeetingsTab({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = roleOf(ref);
    final manage = role?.canManageCommunity ?? false;
    return Scaffold(
      floatingActionButton: manage
          ? FloatingActionButton.extended(
              onPressed: () => _schedule(context, ref),
              icon: const Icon(Icons.add),
              label: const Text('Schedule meeting'),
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
          child: list.isEmpty
              ? ListView(children: const [SizedBox(height: 120), Center(child: Text('No meetings scheduled.'))])
              : ListView.builder(
                  physics: const AlwaysScrollableScrollPhysics(),
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 88),
                  itemCount: list.length,
                  itemBuilder: (_, i) => _MeetingCard(meeting: list[i], canRsvp: role == AppRole.resident),
                ),
        ),
      ),
    );
  }

  Future<void> _schedule(BuildContext context, WidgetRef ref) async {
    final v = await promptFields(context,
        title: 'Schedule meeting',
        labels: const ['Title', 'Venue', 'Agenda'],
        maxLines: const [1, 1, 4],
        confirm: 'Next');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('A title is required.')));
      return;
    }
    final now = DateTime.now();
    final date = await showDatePicker(
        context: context, initialDate: now.add(const Duration(days: 1)), firstDate: now, lastDate: now.add(const Duration(days: 365)));
    if (date == null || !context.mounted) return;
    final time = await showTimePicker(context: context, initialTime: const TimeOfDay(hour: 18, minute: 0));
    if (time == null || !context.mounted) return;
    final at = DateTime(date.year, date.month, date.day, time.hour, time.minute);
    final ok = await runWithToast(
      context,
      () => ref.read(communityRepositoryProvider).scheduleMeeting(
            title: v[0],
            at: at,
            venue: v[1].isEmpty ? null : v[1],
            agenda: v[2].isEmpty ? null : v[2],
          ),
    );
    if (ok) ref.invalidate(meetingsProvider);
  }
}

class _MeetingCard extends ConsumerWidget {
  const _MeetingCard({required this.meeting, required this.canRsvp});
  final Meeting meeting;
  final bool canRsvp;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final upcoming = meeting.isUpcoming(DateTime.now());
    final mine = canRsvp && upcoming ? ref.watch(myRsvpProvider(meeting.id)).valueOrNull : null;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(meeting.title, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 4),
          Text(dateTimeLabel(meeting.scheduledAt) + (upcoming ? '' : ' · past'),
              style: const TextStyle(color: AppColors.neutral500)),
          if (meeting.venue != null && meeting.venue!.isNotEmpty) Text('Venue: ${meeting.venue}'),
          if (meeting.agenda != null && meeting.agenda!.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(meeting.agenda!),
          ],
          if (canRsvp && upcoming) ...[
            const SizedBox(height: 12),
            Wrap(spacing: 8, children: [
              for (final (value, label) in _answers)
                ChoiceChip(
                  label: Text(label),
                  selected: mine == value,
                  onSelected: (_) => _rsvp(context, ref, value),
                ),
            ]),
          ],
        ]),
      ),
    );
  }

  Future<void> _rsvp(BuildContext context, WidgetRef ref, String answer) async {
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).rsvp(meeting.id, answer));
    if (ok) ref.invalidate(myRsvpProvider(meeting.id));
  }
}
