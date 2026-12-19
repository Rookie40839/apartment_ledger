import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/providers.dart';
import '../../core/theme.dart';

/// Logo + title shared by the auth screens. In a build without a fixed
/// API_BASE_URL, long-press the logo to change the server address.
class AuthHeader extends ConsumerWidget {
  const AuthHeader({super.key, required this.subtitle, this.height = 300});
  final String subtitle;
  final double height;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    // AUTH-01: the prototype's tilted dark slab running off the screen, with stacked glass
    // cards that drift slowly. Long-pressing the AL tile edits the server address in builds
    // that allow it.
    final width = MediaQuery.sizeOf(context).width;
    return SizedBox(
      height: height,
      child: ClipRect(
        child: Stack(clipBehavior: Clip.none, children: [
          Positioned(
            left: -140,
            right: -60,
            top: -150,
            height: 400,
            child: Transform(
              alignment: Alignment.center,
              transform: Matrix4.identity()
                ..setEntry(3, 2, 0.0012)
                ..rotateX(0.18)
                ..rotateZ(0.42),
              child: Container(
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(34),
                  gradient: const LinearGradient(
                    begin: Alignment.topLeft,
                    end: Alignment.bottomRight,
                    colors: [Color(0xFF2A5A49), AppColors.forest, AppColors.ink],
                  ),
                  boxShadow: const [BoxShadow(color: Color(0x3310241D), blurRadius: 24, offset: Offset(0, 10))],
                ),
              ),
            ),
          ),
          Positioned(
            right: -20,
            top: 20,
            width: width * 0.62,
            height: 200,
            child: const _GlassStack(),
          ),
          Positioned(
            left: 34,
            top: 36,
            right: 40,
            child: Transform.rotate(
              angle: 0.26,
              alignment: Alignment.topLeft,
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                GestureDetector(
                  onLongPress: ref.read(apiConfigProvider).allowsOverride ? () => _editServer(context, ref) : null,
                  child: Container(
                    width: 44,
                    height: 44,
                    alignment: Alignment.center,
                    decoration: BoxDecoration(
                      color: const Color(0x26FFFFFF),
                      shape: BoxShape.circle,
                      border: Border.all(color: const Color(0x33FFFFFF)),
                    ),
                    child: const Text('AL',
                        style: TextStyle(
                            fontFamily: AppFonts.mono,
                            color: AppColors.warning,
                            fontWeight: FontWeight.w500,
                            fontSize: 15)),
                  ),
                ),
                const SizedBox(height: 16),
                const Text('ApartmentLedger',
                    style: TextStyle(
                        color: Colors.white, fontSize: 28, fontWeight: FontWeight.w700, height: 1.1, letterSpacing: -0.4)),
                const SizedBox(height: 6),
                SizedBox(
                  width: 240,
                  child: Text(subtitle, style: const TextStyle(color: Color(0xCCFFFFFF), fontSize: 13.5, height: 1.35)),
                ),
              ]),
            ),
          ),
        ]),
      ),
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

/// Three translucent rounded cards stacked in perspective that fan out once when the page opens.
class _GlassStack extends StatefulWidget {
  const _GlassStack();
  @override
  State<_GlassStack> createState() => _GlassStackState();
}

class _GlassStackState extends State<_GlassStack> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(vsync: this, duration: const Duration(milliseconds: 1400));

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.of(context).disableAnimations) {
      _c.value = 1;
    } else if (_c.isDismissed) {
      _c.forward();
    }
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _c,
      builder: (context, _) {
        final t = Curves.easeOutCubic.transform(_c.value);
        return Stack(children: [
          for (var i = 0; i < 3; i++)
            Positioned(
              left: 10.0 + i * 16,
              top: 10.0 + i * 22 * t,
              right: 10.0 - i * 6,
              height: 110,
              child: Transform(
                alignment: Alignment.center,
                transform: Matrix4.identity()
                  ..setEntry(3, 2, 0.0015)
                  ..rotateX(0.75)
                  ..rotateZ(0.42),
                child: Container(
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(22),
                    color: Color.fromRGBO(217, 194, 122, 0.10 + i * 0.05),
                    border: Border.all(color: const Color(0x55D9C27A), width: 1),
                  ),
                ),
              ),
            ),
        ]);
      },
    );
  }
}
