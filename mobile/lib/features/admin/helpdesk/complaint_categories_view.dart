import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/theme.dart';
import '../../../shared/async_body.dart';
import '../../../shared/page_header.dart';
import '../../community/community_screen.dart' show promptFields, runWithToast;
import '../../helpdesk/helpdesk_repository.dart';
import 'admin_helpdesk_repository.dart';

/// HD-002: the Categories tab, what residents can file a complaint under. Admins only.
/// Turning one off hides it from new complaints; complaints already filed keep it.
class ComplaintCategoriesView extends ConsumerStatefulWidget {
  const ComplaintCategoriesView({super.key, this.header = const []});
  final List<Widget> header;
  @override
  ConsumerState<ComplaintCategoriesView> createState() => _ComplaintCategoriesViewState();
}

class _ComplaintCategoriesViewState extends ConsumerState<ComplaintCategoriesView> {
  bool _busy = false;

  Future<void> _run(Future<void> Function(AdminHelpdeskRepository repo) action) async {
    if (_busy) return;
    setState(() => _busy = true);
    final ok = await runWithToast(context, () => action(ref.read(adminHelpdeskRepositoryProvider)));
    if (!mounted) return;
    if (ok) ref.invalidate(adminComplaintCategoriesProvider);
    setState(() => _busy = false);
  }

  /// Asks for a name; null when cancelled or left blank.
  Future<String?> _askName(String title, {String initial = ''}) async {
    final v = await promptFields(context, title: title, labels: const ['Name'], initial: [initial]);
    final name = v?.first.trim() ?? '';
    return name.isEmpty || !mounted ? null : name;
  }

  Future<void> _add() async {
    final name = await _askName('Add category');
    if (name != null) await _run((r) => r.addCategory(name));
  }

  Future<void> _rename(ComplaintCategory c) async {
    final name = await _askName('Rename category', initial: c.name);
    if (name != null && name != c.name) await _run((r) => r.renameCategory(c.id, name));
  }

  @override
  Widget build(BuildContext context) {
    return AsyncBody<List<ComplaintCategory>>(
      value: ref.watch(adminComplaintCategoriesProvider),
      onRetry: () => ref.invalidate(adminComplaintCategoriesProvider),
      data: (all) {
        final cats = [...all]..sort((a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()));
        return ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: [
            ...widget.header,
            const Text(
              'Residents choose one of these when they raise a complaint. Turning one off hides it from new complaints.',
              style: TextStyle(color: AppColors.textMuted),
            ),
            const SizedBox(height: 12),
            if (!cats.any((c) => c.active)) ...[
              const Text('No category is on, so residents cannot raise complaints.', style: TextStyle(color: AppColors.danger)),
              const SizedBox(height: 12),
            ],
            if (cats.isNotEmpty)
              AppCard(
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 4),
                child: Column(children: [
                  for (final c in cats)
                    Row(children: [
                      Expanded(child: Text(c.name)),
                      TextButton(onPressed: _busy ? null : () => _rename(c), child: const Text('Rename')),
                      Semantics(
                        label: c.name,
                        child: Switch(
                          value: c.active,
                          onChanged: _busy ? null : (on) => _run((r) => r.setCategoryActive(c.id, on)),
                        ),
                      ),
                    ]),
                ]),
              ),
            const SizedBox(height: 12),
            FilledButton(onPressed: _busy ? null : _add, child: const Text('Add category')),
          ],
        );
      },
    );
  }
}
