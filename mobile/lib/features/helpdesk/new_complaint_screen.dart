import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/api_error.dart';
import '../../shared/async_body.dart';
import 'attachment_uploader.dart';
import 'helpdesk_repository.dart';
import '../../shared/page_header.dart';
import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/motion.dart';
import '../account/profile_repository.dart';

class NewComplaintScreen extends ConsumerWidget {
  const NewComplaintScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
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
    final aptCode = ref.watch(profileProvider).valueOrNull?.aptCode;
    return ListView(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
        children: staggered([
          const PageHeader(
            eyebrow: 'Helpdesk · Resident',
            title: 'Raise complaint',
            barTitle: 'Raise complaint',
            subtitle: 'Tell the helpdesk what is wrong. Photos help.',
          ),
          const AdStrip(placement: AdPlacement.top, screen: 'HELPDESK'),
          const SizedBox(height: 8),
          AppCard(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const FieldLabel('Category'),
              DropdownButtonFormField<String>(
                initialValue: _categoryId,
                isExpanded: true,
                hint: const Text('Choose one'),
                icon: const Icon(LucideIcons.chevronDown, size: 18),
                items: [for (final c in widget.categories) DropdownMenuItem(value: c.id, child: Text(c.name))],
                onChanged: _busy ? null : (v) => setState(() => _categoryId = v),
              ),
              const SizedBox(height: 12),
              ValueListenableBuilder(
                valueListenable: _title,
                builder: (_, v, __) => FieldLabel('Title', hint: '(${v.text.length}/100)'),
              ),
              TextField(
                controller: _title,
                maxLength: 100,
                decoration: const InputDecoration(hintText: 'What is happening?', counterText: ''),
              ),
              const SizedBox(height: 12),
              ValueListenableBuilder(
                valueListenable: _description,
                builder: (_, v, __) => FieldLabel('Description', hint: '(${v.text.length} characters)'),
              ),
              TextField(
                controller: _description,
                minLines: 4,
                maxLines: 8,
                decoration: const InputDecoration(hintText: 'Where, when, and what you noticed'),
              ),
            ]),
          ),
          const SizedBox(height: 12),
          AppCard(
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Row(children: [
                const Expanded(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Text('Photos', style: TextStyle(fontWeight: FontWeight.w700, fontSize: 14)),
                    Text('JPG or PNG · up to $_maxPhotos photos', style: TextStyle(fontSize: 12, color: AppColors.textMuted)),
                  ]),
                ),
                StatusPill('${_photos.length}/$_maxPhotos', dot: false),
              ]),
              const SizedBox(height: 10),
              for (var i = 0; i < _photos.length; i++)
                Padding(
                  padding: const EdgeInsets.only(bottom: 8),
                  child: InputChip(
                    avatar: const Icon(LucideIcons.image, size: 16),
                    label: Text(_photos[i].name, overflow: TextOverflow.ellipsis),
                    onDeleted: _busy ? null : () => setState(() => _photos.removeAt(i)),
                  ),
                ),
              if (_photos.length < _maxPhotos)
                InkWell(
                  borderRadius: BorderRadius.circular(AppRadii.button),
                  onTap: _busy ? null : _addPhoto,
                  child: Container(
                    padding: const EdgeInsets.symmetric(vertical: 14, horizontal: 14),
                    decoration: BoxDecoration(
                      color: const Color(0xFFF6F8F7),
                      borderRadius: BorderRadius.circular(AppRadii.button),
                      border: Border.all(color: AppColors.border),
                    ),
                    child: const Row(children: [
                      Icon(LucideIcons.camera, size: 18, color: AppColors.textMuted),
                      SizedBox(width: 10),
                      Text('Tap to add a photo', style: TextStyle(color: AppColors.textMuted, fontSize: 13)),
                    ]),
                  ),
                ),
            ]),
          ),
          if (aptCode != null) ...[
            const SizedBox(height: 12),
            InfoNote(
              child: Text.rich(TextSpan(children: [
                const TextSpan(text: 'Your apartment code '),
                TextSpan(text: aptCode, style: const TextStyle(fontFamily: AppFonts.mono, fontWeight: FontWeight.w600)),
                const TextSpan(text: ' is attached to this ticket automatically.'),
              ])),
            ),
          ],
          const SizedBox(height: 16),
          if (_error != null)
            Padding(
              padding: const EdgeInsets.only(bottom: 12),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          PressScale(
            child: FilledButton(
              onPressed: _busy ? null : _submit,
              child: _busy
                  ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2))
                  : const Text('Submit complaint'),
            ),
          ),
          const SizedBox(height: 12),
          const AdStrip(placement: AdPlacement.bottom, screen: 'HELPDESK'),
        ]));
  }
}
