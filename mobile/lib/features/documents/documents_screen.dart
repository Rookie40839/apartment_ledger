import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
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
import '../../shared/eyebrow_label.dart';
import '../../shared/page_header.dart';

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
      appBar: AppBar(title: const Text('Documents')),
      floatingActionButton: admin
          ? DarkPillFab(
              onPressed: () => _upload(context, ref, cats.valueOrNull ?? const []),
              icon: Icons.upload_file,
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

  Future<void> _upload(BuildContext context, WidgetRef ref, List<DocumentCategory> cats) async {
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

class _Grouped extends StatelessWidget {
  const _Grouped({required this.docs, required this.categories, required this.admin});
  final List<SocietyDocument> docs;
  final List<DocumentCategory> categories;
  final bool admin;

  @override
  Widget build(BuildContext context) {
    final names = {for (final c in categories) c.id: c.name};
    final groups = <String, List<SocietyDocument>>{};
    for (final d in docs) {
      groups.putIfAbsent(names[d.categoryId] ?? 'Other', () => []).add(d);
    }
    for (final g in groups.values) {
      g.sort((a, b) => (b.pinned ? 1 : 0).compareTo(a.pinned ? 1 : 0)); // pinned first, stable otherwise
    }
    final keys = groups.keys.toList()..sort();
    return ListView(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 96),
      children: [
        // DS3 (RES-07): Canva title, ad, then documents under eyebrow category labels.
        const AdStrip(placement: AdPlacement.top, screen: 'DOCUMENTS'),
        const SizedBox(height: 6),
        const PageHeader(title: 'Society documents', subtitle: 'Bylaws, minutes, circulars and forms from your committee.'),
        if (docs.isEmpty)
          const Padding(padding: EdgeInsets.only(top: 60), child: Center(child: Text('No documents yet.'))),
        for (final k in keys) ...[
          Padding(
            padding: const EdgeInsets.only(top: 12, bottom: 8),
            child: EyebrowLabel(k),
          ),
          for (final d in groups[k]!) _DocTile(doc: d, admin: admin),
        ],
      ],
    );
  }
}

class _DocTile extends ConsumerWidget {
  const _DocTile({required this.doc, required this.admin});
  final SocietyDocument doc;
  final bool admin;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Card(
      child: ListTile(
        leading: Icon(doc.pinned ? Icons.push_pin : Icons.description_outlined, color: AppColors.primary),
        title: Text(doc.title),
        subtitle: Text([
          if (doc.archived) 'Archived',
          if (doc.description != null && doc.description!.isNotEmpty) doc.description!,
          dayLabel(doc.uploadedAt),
        ].join(' · ')),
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
            : null,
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
