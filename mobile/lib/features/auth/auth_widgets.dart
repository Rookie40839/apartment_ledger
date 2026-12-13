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
    // DS3 (AUTH-01): the dark welcome header. Long-pressing the AL tile edits the server
    // address in builds that allow it.
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.fromLTRB(20, 20, 20, 24),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadii.dialog),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [AppColors.forest, AppColors.ink],
        ),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        GestureDetector(
          onLongPress: ref.read(apiConfigProvider).allowsOverride ? () => _editServer(context, ref) : null,
          child: Container(
            width: 44,
            height: 44,
            alignment: Alignment.center,
            decoration: BoxDecoration(
              color: const Color(0x26FFFFFF),
              borderRadius: BorderRadius.circular(AppRadii.button),
            ),
            child: const Text('AL',
                style: TextStyle(
                    fontFamily: AppFonts.mono, color: AppColors.warning, fontWeight: FontWeight.w500, fontSize: 15)),
          ),
        ),
        const SizedBox(height: 18),
        const Text('ApartmentLedger',
            style: TextStyle(color: Colors.white, fontSize: 26, fontWeight: FontWeight.w700, height: 1.1)),
        const SizedBox(height: 6),
        Text(subtitle, style: const TextStyle(color: Color(0xCCFFFFFF), fontSize: 14)),
      ]),
    );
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
