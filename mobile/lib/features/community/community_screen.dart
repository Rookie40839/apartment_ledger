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

/// Notices, meetings, polls and discussions (RES-08..10). Used by residents and by admins.
/// DS3: the Polls tab stays even though the Canva text says polls are not in the app.
class CommunityScreen extends StatelessWidget {
  const CommunityScreen({super.key, this.tab});

  /// The tab to start on: 'meetings' or 'polls'; anything else is Notices.
  final String? tab;

  @override
  Widget build(BuildContext context) {
    return DefaultTabController(
      key: ValueKey(tab), // a link to another tab also works once this screen is open
      length: 4,
      initialIndex: switch (tab) { 'meetings' => 1, 'polls' => 2, _ => 0 },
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
  List<String> initial = const [],
  String confirm = 'Save',
}) =>
    showDialog<List<String>>(
      context: context,
      builder: (_) => _FieldsDialog(title: title, labels: labels, maxLines: maxLines, initial: initial, confirm: confirm),
    );

/// Owns its controllers so they are disposed only when the dialog is gone, not while its
/// closing animation is still drawing the fields.
class _FieldsDialog extends StatefulWidget {
  const _FieldsDialog({required this.title, required this.labels, required this.maxLines, required this.initial, required this.confirm});
  final String title;
  final List<String> labels;
  final List<int> maxLines;
  final List<String> initial;
  final String confirm;
  @override
  State<_FieldsDialog> createState() => _FieldsDialogState();
}

class _FieldsDialogState extends State<_FieldsDialog> {
  late final _controllers = [
    for (var i = 0; i < widget.labels.length; i++)
      TextEditingController(text: i < widget.initial.length ? widget.initial[i] : ''),
  ];

  @override
  void dispose() {
    for (final c in _controllers) {
      c.dispose();
    }
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(widget.title),
      content: SingleChildScrollView(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          for (var i = 0; i < widget.labels.length; i++)
            Padding(
              padding: const EdgeInsets.only(bottom: 8),
              child: TextField(
                controller: _controllers[i],
                minLines: 1,
                maxLines: i < widget.maxLines.length ? widget.maxLines[i] : 1,
                decoration: InputDecoration(labelText: widget.labels[i]),
              ),
            ),
        ]),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
        FilledButton(
          onPressed: () => Navigator.pop(context, [for (final c in _controllers) c.text.trim()]),
          child: Text(widget.confirm),
        ),
      ],
    );
  }
}
