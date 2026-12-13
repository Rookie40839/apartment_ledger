import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../shared/async_body.dart';
import 'attachment_uploader.dart';
import 'helpdesk_repository.dart';
import '../../shared/page_header.dart';

class NewComplaintScreen extends ConsumerWidget {
  const NewComplaintScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('New complaint')),
      body: AsyncBody<List<ComplaintCategory>>(
        value: ref.watch(categoriesProvider),
        onRetry: () => ref.invalidate(categoriesProvider),
        data: (cats) => cats.isEmpty
            ? const Center(child: Text('Your society has not set up complaint categories yet.'))
            : _Form(categories: cats),
      ),
    );
  }
}

class _Form extends ConsumerStatefulWidget {
  const _Form({required this.categories});
  final List<ComplaintCategory> categories;
  @override
  ConsumerState<_Form> createState() => _FormState();
}

class _FormState extends ConsumerState<_Form> {
  static const _maxPhotos = 3;
  final _title = TextEditingController();
  final _description = TextEditingController();
  final _photos = <PickedPhoto>[];
  String? _categoryId;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _title.dispose();
    _description.dispose();
    super.dispose();
  }

  Future<void> _addPhoto() async {
    try {
      final photo = await ref.read(attachmentUploaderProvider).pickPhoto();
      if (photo != null && mounted) setState(() => _photos.add(photo));
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Future<void> _submit() async {
    if (_busy) return;
    if (_categoryId == null || _title.text.trim().isEmpty || _description.text.trim().isEmpty) {
      setState(() => _error = 'Choose a category and fill in the title and description.');
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final uploader = ref.read(attachmentUploaderProvider);
      final keys = <String>[];
      for (final p in _photos) {
        keys.add(await uploader.upload(p));
      }
      await ref.read(helpdeskRepositoryProvider).create(
            categoryId: _categoryId!,
            title: _title.text.trim(),
            description: _description.text.trim(),
            attachmentKeys: keys,
          );
      ref.invalidate(complaintsProvider);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Complaint submitted.')));
      context.go('/resident/helpdesk');
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    // DS3 (RES-05): the Canva title over the same form and checks.
    return ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 24), children: [
      const PageHeader(
        title: 'Raise a complaint',
        subtitle: 'Tell the committee what is wrong. You can follow it here until it is resolved.',
      ),
      InputDecorator(
        decoration: const InputDecoration(labelText: 'Category'),
        child: DropdownButtonHideUnderline(
          child: DropdownButton<String>(
            isExpanded: true,
            value: _categoryId,
            hint: const Text('Choose one'),
            items: [for (final c in widget.categories) DropdownMenuItem(value: c.id, child: Text(c.name))],
            onChanged: _busy ? null : (v) => setState(() => _categoryId = v),
          ),
        ),
      ),
      const SizedBox(height: 12),
      TextField(
        controller: _title,
        maxLength: 100,
        decoration: const InputDecoration(labelText: 'Title'),
      ),
      TextField(
        controller: _description,
        minLines: 4,
        maxLines: 8,
        decoration: const InputDecoration(labelText: 'Describe the problem', alignLabelWithHint: true),
      ),
      const SizedBox(height: 12),
      Wrap(spacing: 8, runSpacing: 8, children: [
        for (var i = 0; i < _photos.length; i++)
          InputChip(
            label: Text(_photos[i].name, overflow: TextOverflow.ellipsis),
            onDeleted: _busy ? null : () => setState(() => _photos.removeAt(i)),
          ),
        if (_photos.length < _maxPhotos)
          ActionChip(
            avatar: const Icon(Icons.add_a_photo_outlined, size: 18),
            label: const Text('Add photo (optional)'),
            onPressed: _busy ? null : _addPhoto,
          ),
      ]),
      const SizedBox(height: 16),
      if (_error != null)
        Padding(
          padding: const EdgeInsets.only(bottom: 12),
          child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
        ),
      FilledButton(
        onPressed: _busy ? null : _submit,
        child: _busy
            ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
            : const Text('Submit'),
      ),
    ]);
  }
}
