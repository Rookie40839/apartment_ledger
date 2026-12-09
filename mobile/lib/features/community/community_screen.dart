import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../core/role.dart';
import '../auth/session_provider.dart';
import 'discussions_tab.dart';
import 'meetings_tab.dart';
import 'notices_tab.dart';
import 'polls_tab.dart';

/// Notices, meetings, polls and discussions. Used by residents and by admins.
class CommunityScreen extends StatelessWidget {
  const CommunityScreen({super.key});

  @override
  Widget build(BuildContext context) {
    return DefaultTabController(
      length: 4,
      child: Scaffold(
        appBar: AppBar(
          title: const Text('Community'),
          bottom: const TabBar(isScrollable: true, tabs: [Tab(text: 'Notices'), Tab(text: 'Meetings'), Tab(text: 'Polls'), Tab(text: 'Discussions')]),
        ),
        body: const TabBarView(children: [NoticesTab(), MeetingsTab(), PollsTab(), DiscussionsTab()]),
      ),
    );
  }
}

AppRole? roleOf(WidgetRef ref) => ref.watch(sessionProvider).valueOrNull?.role;

String dateTimeLabel(DateTime? d) => d == null ? '-' : DateFormat('EEE d MMM, h:mm a').format(d.toLocal());
String dayLabel(DateTime? d) => d == null ? '-' : DateFormat('d MMM y').format(d.toLocal());

/// Runs [action], showing the server's message in a snackbar if it fails. Returns true on success.
Future<bool> runWithToast(BuildContext context, Future<void> Function() action) async {
  final messenger = ScaffoldMessenger.of(context);
  try {
    await action();
    return true;
  } on ApiError catch (e) {
    messenger.showSnackBar(SnackBar(content: Text(e.message)));
    return false;
  }
}

/// A dialog with text fields. Returns the entered values in order, or null if cancelled.
Future<List<String>?> promptFields(
  BuildContext context, {
  required String title,
  required List<String> labels,
  List<int> maxLines = const [],
  String confirm = 'Save',
}) async {
  final controllers = [for (final _ in labels) TextEditingController()];
  final result = await showDialog<List<String>>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Text(title),
      content: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          for (var i = 0; i < labels.length; i++)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: TextField(
                controller: controllers[i],
                minLines: 1,
                maxLines: i < maxLines.length ? maxLines[i] : 1,
                decoration: InputDecoration(labelText: labels[i]),
              ),
            ),
        ]),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Cancel')),
        FilledButton(
          onPressed: () => Navigator.pop(ctx, [for (final c in controllers) c.text.trim()]),
          child: Text(confirm),
        ),
      ],
    ),
  );
  for (final c in controllers) {
    c.dispose();
  }
  return result;
}
