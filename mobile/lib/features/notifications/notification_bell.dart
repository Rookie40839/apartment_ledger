import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import 'notifications_repository.dart';

/// "0" hides the badge; large counts are capped so the badge stays small.
String badgeText(int unread) => unread > 99 ? '99+' : '$unread';

/// App bar bell with the unread count. While loading or on error it is a plain bell:
/// the badge is a hint, not something worth an error message.
class NotificationBell extends ConsumerWidget {
  const NotificationBell({super.key, required this.path});

  /// Where the notifications list lives in the current shell.
  final String path;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final unread = ref.watch(unreadCountProvider).valueOrNull ?? 0;
    return IconButton(
      tooltip: 'Notifications',
      onPressed: () async {
        await context.push<void>(path);
        // The dashboard stays alive under the list, so refresh its count on the way back.
        if (context.mounted) ref.invalidate(unreadCountProvider);
      },
      icon: Badge(
        isLabelVisible: unread > 0,
        label: Text(badgeText(unread)),
        child: const Icon(Icons.notifications_outlined),
      ),
    );
  }
}
