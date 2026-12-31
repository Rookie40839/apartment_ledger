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
import '../../shared/ad_strip.dart';
import '../../shared/filter_chips.dart';
import '../../shared/page_header.dart';

/// Notices, meetings, polls and discussions (RES-08..10). Used by residents and by admins.
/// DS3: the Polls tab stays even though the Canva text says polls are not in the app.
class CommunityScreen extends StatelessWidget {
  const CommunityScreen({super.key, this.tab});

  /// The tab to start on: 'meetings', 'polls' or 'discussions'; anything else is Notices.
  final String? tab;

  @override
  Widget build(BuildContext context) {
    return DefaultTabController(
      key: ValueKey(tab), // a link to another tab also works once this screen is open
      length: 4,
      initialIndex: switch (tab) { 'meetings' => 1, 'polls' => 2, 'discussions' => 3, _ => 0 },
      child: const Scaffold(
        body: Column(children: [
          _CommunityTabs(),
          Expanded(child: TabBarView(children: [NoticesTab(), MeetingsTab(), PollsTab(), DiscussionsTab()])),
        ]),
      ),
    );
  }
}

/// The four parts of Community as pill chips that follow the tab controller.
class _CommunityTabs extends StatefulWidget {
  const _CommunityTabs();

  @override
  State<_CommunityTabs> createState() => _CommunityTabsState();
}

class _CommunityTabsState extends State<_CommunityTabs> {
  TabController? _c;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final c = DefaultTabController.of(context);
    if (c != _c) {
      _c?.removeListener(_changed);
      _c = c..addListener(_changed);
    }
  }

  void _changed() {
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    _c?.removeListener(_changed);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 6, 16, 4),
        child: FilterChips<int>(
          options: const [(0, 'Notices'), (1, 'Meetings'), (2, 'Polls'), (3, 'Discussions')],
          selected: _c?.index ?? 0,
          onSelected: (i) => _c?.animateTo(i),
        ),
      );
}

/// The top of each Community part: title, line and the ad, as on the prototype's screens.
List<Widget> communityHeader({required String title, required String subtitle, required String screen}) => [
      PageHeader(eyebrow: 'Community', title: title, subtitle: subtitle),
      AdStrip(placement: AdPlacement.top, screen: screen),
      const SizedBox(height: 10),
    ];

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

/// Asks before something that cannot be undone. True only when the person confirms.
Future<bool> confirmAction(BuildContext context, {required String title, required String text, required String confirm, String keep = 'Cancel'}) async =>
    await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(title),
        content: Text(text),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: Text(keep)),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: Text(confirm)),
        ],
      ),
    ) ??
    false;

/// A dialog with text fields. Returns the entered values in order, or null if cancelled. With [checkbox], one more
/// value at the end: 'true' when it is ticked, else empty.
Future<List<String>?> promptFields(
  BuildContext context, {
  required String title,
  required List<String> labels,
  List<int> maxLines = const [],
  List<String> initial = const [],
  String confirm = 'Save',
  String? checkbox,
}) =>
    showDialog<List<String>>(
      context: context,
      builder: (_) => _FieldsDialog(title: title, labels: labels, maxLines: maxLines, initial: initial, confirm: confirm, checkbox: checkbox),
    );

/// Owns its controllers so they are disposed only when the dialog is gone, not while its
/// closing animation is still drawing the fields.
class _FieldsDialog extends StatefulWidget {
  const _FieldsDialog({required this.title, required this.labels, required this.maxLines, required this.initial, required this.confirm, this.checkbox});
  final String title;
  final List<String> labels;
  final List<int> maxLines;
  final List<String> initial;
  final String confirm;
  final String? checkbox;
  @override
  State<_FieldsDialog> createState() => _FieldsDialogState();
}

class _FieldsDialogState extends State<_FieldsDialog> {
  bool _ticked = false;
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
          if (widget.checkbox != null)
            CheckboxListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(widget.checkbox!),
              value: _ticked,
              onChanged: (v) => setState(() => _ticked = v ?? false),
            ),
        ]),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancel')),
        FilledButton(
          onPressed: () => Navigator.pop(context, [for (final c in _controllers) c.text.trim(), if (widget.checkbox != null) _ticked ? 'true' : '']),
          child: Text(widget.confirm),
        ),
      ],
    );
  }
}
