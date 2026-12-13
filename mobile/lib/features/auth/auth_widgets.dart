import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/providers.dart';
import '../../core/theme.dart';

/// Logo + title shared by the auth screens. In a build without a fixed
/// API_BASE_URL, long-press the logo to change the server address.
class AuthHeader extends ConsumerWidget {
  const AuthHeader({super.key, required this.subtitle});
  final String subtitle;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Column(children: [
      GestureDetector(
        onLongPress: ref.read(apiConfigProvider).allowsOverride ? () => _editServer(context, ref) : null,
        child: Container(
          width: 64,
          height: 64,
          decoration: BoxDecoration(color: AppColors.primary, borderRadius: BorderRadius.circular(16)),
          child: const Icon(Icons.apartment, color: Colors.white, size: 36),
        ),
      ),
      const SizedBox(height: 12),
      Text('ApartmentLedger', style: Theme.of(context).textTheme.headlineSmall),
      const SizedBox(height: 4),
      Text(subtitle, style: const TextStyle(color: AppColors.neutral500)),
    ]);
  }

  Future<void> _editServer(BuildContext context, WidgetRef ref) async {
    final config = ref.read(apiConfigProvider);
    final controller = TextEditingController(text: await config.baseUrl());
    if (!context.mounted) return;
    await showDialog<void>(
      context: context,
      builder: (ctx) {
        String? error;
        return StatefulBuilder(builder: (ctx, setState) {
          return AlertDialog(
            title: const Text('Server address'),
            content: Column(mainAxisSize: MainAxisSize.min, children: [
              TextField(
                controller: controller,
                keyboardType: TextInputType.url,
                autocorrect: false,
                decoration: InputDecoration(hintText: 'http://192.168.1.5:8080', errorText: error),
              ),
            ]),
            actions: [
              TextButton(
                onPressed: () async {
                  await config.setOverride(null);
                  if (ctx.mounted) Navigator.pop(ctx);
                },
                child: const Text('Reset'),
              ),
              FilledButton(
                onPressed: () async {
                  try {
                    await config.setOverride(controller.text);
                    if (ctx.mounted) Navigator.pop(ctx);
                  } on ArgumentError catch (e) {
                    setState(() => error = e.message.toString());
                  }
                },
                child: const Text('Save'),
              ),
            ],
          );
        });
      },
    );
    controller.dispose();
  }
}

class ErrorText extends StatelessWidget {
  const ErrorText(this.message, {super.key});
  final String? message;

  @override
  Widget build(BuildContext context) {
    if (message == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: Text(message!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
    );
  }
}
