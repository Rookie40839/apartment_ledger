import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/api_error.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import '../auth/session_provider.dart';
import '../community/community_screen.dart' show dayLabel, promptFields, runWithToast;
import 'documents_repository.dart';
import '../../shared/ad_strip.dart';
import '../../shared/dark_pill_fab.dart';
import '../../shared/page_header.dart';
import '../../shared/filter_chips.dart';
import '../../shared/motion.dart';

const _maxBytes = 5 * 1024 * 1024;

/// Society documents grouped by category. Residents can open them; admins can also upload and manage.
class DocumentsScreen extends ConsumerWidget {
  const DocumentsScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final admin = ref.watch(sessionProvider).valueOrNull?.role.canManageCommunity ?? false;
    final docs = ref.watch(documentsProvider);
    final cats = ref.watch(documentCategoriesProvider);
    return Scaffold(
      floatingActionButton: admin
          ? DarkPillFab(
              onPressed: () => _upload(context, ref, cats),
              icon: LucideIcons.upload,
              label: 'Upload',
            )
          : null,
      body: AsyncBody<List<SocietyDocument>>(
        value: docs,
        onRetry: () {
          ref.invalidate(documentsProvider);
          ref.invalidate(documentCategoriesProvider);
        },
        data: (list) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(documentsProvider);
            ref.invalidate(documentCategoriesProvider);
            await ref.read(documentsProvider.future);
          },
          child: _Grouped(docs: list, categories: cats.valueOrNull ?? const [], admin: admin),
        ),
      ),
    );
  }

  Future<void> _upload(BuildContext context, WidgetRef ref, AsyncValue<List<DocumentCategory>> loaded) async {
    final cats = loaded.valueOrNull;
    if (cats == null) {
      // Loading or failed is not the same as none set up.
      if (loaded.hasError) ref.invalidate(documentCategoriesProvider);
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('The document categories have not loaded yet. Try again in a moment.')));
      return;
    }
    if (cats.isEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('No document categories are set up yet.')));
      return;
    }
    final messenger = ScaffoldMessenger.of(context);
    final file = await FilePicker.pickFile(
      type: FileType.custom,
      allowedExtensions: const ['pdf', 'png', 'jpg', 'jpeg', 'webp'],
    );
    if (file == null || !context.mounted) return;
    final type = documentContentTypeFor(file.name);
    if (type == null) {
      messenger.showSnackBar(const SnackBar(content: Text('Choose a PDF, JPG, PNG or WebP file.')));
      return;
    }
    final bytes = await file.readAsBytes();
    if (bytes.isEmpty || bytes.length > _maxBytes) {
      messenger.showSnackBar(const SnackBar(content: Text('The file must be between 1 byte and 5 MB.')));
      return;
    }
    if (!context.mounted) return;
    final category = await _pickCategory(context, cats);
    if (category == null || !context.mounted) return;
    final v = await promptFields(context,
        title: 'Document details', labels: const ['Title', 'Description (optional)'], confirm: 'Upload');
    if (v == null || !context.mounted) return;
    if (v[0].isEmpty) {
      messenger.showSnackBar(const SnackBar(content: Text('A title is required.')));
      return;
    }
    messenger.showSnackBar(const SnackBar(content: Text('Uploading…')));
    final ok = await runWithToast(
      context,
      () => ref.read(documentsRepositoryProvider).upload(
            categoryId: category.id,
            title: v[0],
            description: v[1],
            fileName: file.name,
            contentType: type,
            bytes: bytes,
          ),
    );
    messenger.hideCurrentSnackBar();
    if (ok) {
      ref.invalidate(documentsProvider);
      messenger.showSnackBar(const SnackBar(content: Text('Document uploaded.')));
    }
  }

  Future<DocumentCategory?> _pickCategory(BuildContext context, List<DocumentCategory> cats) {
    return showDialog<DocumentCategory>(
      context: context,
      builder: (ctx) => SimpleDialog(
        title: const Text('Category'),
        children: [for (final c in cats) SimpleDialogOption(onPressed: () => Navigator.pop(ctx, c), child: Text(c.name))],
      ),
    );
  }
}

/// DS3 (RES-07): title, ad, search, category chips, pinned documents, then all of them.
class _Grouped extends StatefulWidget {
  const _Grouped({required this.docs, required this.categories, required this.admin});
  final List<SocietyDocument> docs;
  final List<DocumentCategory> categories;
  final bool admin;

  @override
  State<_Grouped> createState() => _GroupedState();
}

class _GroupedState extends State<_Grouped> {
  String _query = '';
  String? _category; // null: all

  @override
  Widget build(BuildContext context) {
    final names = {for (final c in widget.categories) c.id: c.name};
    final q = _query.trim().toLowerCase();
    final shown = [
      for (final d in widget.docs)
        if ((_category == null || d.categoryId == _category) &&
            (q.isEmpty || d.title.toLowerCase().contains(q) || (d.description ?? '').toLowerCase().contains(q)))
          d
    ];
    final pinned = [for (final d in shown) if (d.pinned) d];
    return ListView(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 96),
      children: staggered([
        const PageHeader(
            eyebrow: 'Documents', title: 'Documents', subtitle: 'Bylaws, minutes, certificates and agreements.'),
        const AdStrip(placement: AdPlacement.top, screen: 'DOCUMENTS'),
        const SizedBox(height: 10),
        TextField(
          onChanged: (v) => setState(() => _query = v),
          decoration: const InputDecoration(
            hintText: 'Search title or description',
            prefixIcon: Icon(LucideIcons.search, size: 18),
          ),
        ),
        const SizedBox(height: 12),
        FilterChips<String?>(
          options: [(null, 'All'), for (final c in widget.categories) (c.id, c.name)],
          selected: _category,
          onSelected: (v) => setState(() => _category = v),
        ),
        const SizedBox(height: 16),
        if (widget.docs.isEmpty)
          const Padding(padding: EdgeInsets.only(top: 60), child: Center(child: Text('No documents yet.')))
        else if (shown.isEmpty)
          const Padding(
            padding: EdgeInsets.only(top: 40),
            child: Center(child: Text('No documents match.', style: TextStyle(color: AppColors.textMuted))),
          ),
        if (pinned.isNotEmpty) ...[
          const Row(children: [
            Icon(LucideIcons.star, size: 16, color: AppColors.text),
            SizedBox(width: 6),
            Text('Pinned', style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
          ]),
          const SizedBox(height: 10),
          _DocGroup(docs: pinned, names: names, admin: widget.admin),
          const SizedBox(height: 18),
        ],
        if (shown.isNotEmpty) ...[
          SectionHeader('All documents', trailing: '${shown.length} ${shown.length == 1 ? 'file' : 'files'}'),
          _DocGroup(docs: shown, names: names, admin: widget.admin),
        ],
        const SizedBox(height: 12),
        const AdStrip(placement: AdPlacement.bottom, screen: 'DOCUMENTS'),
      ]),
    );
  }
}

/// Documents in one white card, separated by lines.
class _DocGroup extends StatelessWidget {
  const _DocGroup({required this.docs, required this.names, required this.admin});
  final List<SocietyDocument> docs;
  final Map<String, String> names;
  final bool admin;

  @override
  Widget build(BuildContext context) => DecoratedBox(
        decoration: cardDecoration(),
        child: Column(children: [
          for (final (i, d) in docs.indexed) ...[
            if (i > 0) const Divider(indent: 14, endIndent: 14),
            _DocTile(doc: d, admin: admin, category: names[d.categoryId]),
          ],
        ]),
      );
}

class _DocTile extends ConsumerWidget {
  const _DocTile({required this.doc, required this.admin, this.category});
  final SocietyDocument doc;
  final bool admin;
  final String? category;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Material(
      color: Colors.transparent,
      child: ListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 4),
        leading: Container(
          width: 38,
          height: 38,
          decoration: BoxDecoration(color: AppColors.dangerSoft, borderRadius: BorderRadius.circular(10)),
          child: const Icon(LucideIcons.fileText, size: 18, color: AppColors.danger),
        ),
        title: Text(doc.title, style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 14)),
        subtitle: Text(
          [
            if (doc.archived) 'Archived',
            if (category != null) category!,
            dayLabel(doc.uploadedAt),
          ].join(' · '),
          style: const TextStyle(fontSize: 12, color: AppColors.textMuted),
        ),
        onTap: () => _open(context, ref),
        trailing: admin
            ? PopupMenuButton<String>(
                onSelected: (v) => _manage(context, ref, v),
                itemBuilder: (_) => [
                  PopupMenuItem(value: 'pin', child: Text(doc.pinned ? 'Unpin' : 'Pin')),
                  PopupMenuItem(value: 'archive', child: Text(doc.archived ? 'Unarchive' : 'Archive')),
                  const PopupMenuItem(value: 'delete', child: Text('Delete')),
                ],
              )
            : IconButton(
                tooltip: 'Open',
                icon: const Icon(LucideIcons.download, size: 18, color: AppColors.text),
                onPressed: () => _open(context, ref),
              ),
      ),
    );
  }

  Future<void> _open(BuildContext context, WidgetRef ref) async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final url = await ref.read(documentsRepositoryProvider).downloadUrl(doc.id);
      final launched = await launchUrl(Uri.parse(url), mode: LaunchMode.externalApplication);
      if (!launched) messenger.showSnackBar(const SnackBar(content: Text('No app could open this document.')));
    } on ApiError catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  Future<void> _manage(BuildContext context, WidgetRef ref, String action) async {
    final repo = ref.read(documentsRepositoryProvider);
    if (action == 'delete') {
      final sure = await showDialog<bool>(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Text('Delete this document?'),
          content: const Text('This cannot be undone. To hide it instead, use Archive.'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
            FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Delete')),
          ],
        ),
      );
      if (sure != true || !context.mounted) return;
    }
    final ok = await runWithToast(context, () {
      switch (action) {
        case 'pin':
          return repo.pin(doc.id, !doc.pinned);
        case 'archive':
          return repo.archive(doc.id, !doc.archived);
        default:
          return repo.delete(doc.id);
      }
    });
    if (ok) ref.invalidate(documentsProvider);
  }
}
