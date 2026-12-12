import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/money.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import '../auth/session_provider.dart';
import '../notifications/notification_bell.dart';
import '../notifications/notifications_repository.dart';
import 'dashboard_repository.dart';

class ResidentDashboardScreen extends ConsumerWidget {
  const ResidentDashboardScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final value = ref.watch(residentDashboardProvider);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Home'),
        actions: [
          const NotificationBell(path: '/resident/notifications'),
          PopupMenuButton<String>(
            tooltip: 'Account',
            onSelected: (v) {
              if (v == 'password') context.go('/resident/change-password');
              if (v == 'delete') context.go('/resident/delete-account');
              if (v == 'logout') ref.read(sessionProvider.notifier).logout();
            },
            itemBuilder: (_) => const [
              PopupMenuItem(value: 'password', child: Text('Change password')),
              PopupMenuItem(value: 'logout', child: Text('Sign out')),
              PopupMenuItem(value: 'delete', child: Text('Delete account')),
            ],
          ),
        ],
      ),
      body: AsyncBody<ResidentDashboard>(
        value: value,
        onRetry: () => ref.invalidate(residentDashboardProvider),
        data: (d) => RefreshIndicator(
          onRefresh: () {
            ref.invalidate(unreadCountProvider);
            return ref.refresh(residentDashboardProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.all(16),
            children: [
              _DuesCard(paise: d.totalUnpaidAmount, onPay: () => context.go('/resident/dues')),
              const SizedBox(height: 12),
              _StatTile(Icons.support_agent, 'Open complaints', d.pendingComplaints, () => context.go('/resident/helpdesk')),
              _StatTile(Icons.event, 'Upcoming meetings', d.upcomingMeetings, () => context.go('/resident/community')),
              _StatTile(Icons.campaign, 'Active notices', d.unreadNotices, () => context.go('/resident/community')),
            ],
          ),
        ),
      ),
    );
  }
}

class _DuesCard extends StatelessWidget {
  const _DuesCard({required this.paise, required this.onPay});
  final int paise;
  final VoidCallback onPay;

  @override
  Widget build(BuildContext context) {
    final due = paise > 0;
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(20),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Text('Amount due', style: TextStyle(color: AppColors.neutral500)),
          const SizedBox(height: 4),
          Text(formatPaise(paise), style: Theme.of(context).textTheme.headlineMedium),
          const SizedBox(height: 12),
          if (due)
            FilledButton(onPressed: onPay, child: const Text('View and pay'))
          else
            const Text("You're all paid up.", style: TextStyle(color: AppColors.accent)),
        ]),
      ),
    );
  }
}

class _StatTile extends StatelessWidget {
  const _StatTile(this.icon, this.label, this.count, this.onTap);
  final IconData icon;
  final String label;
  final int count;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) => Card(
        child: ListTile(
          leading: Icon(icon, color: AppColors.primary),
          title: Text(label),
          trailing: Text('$count', style: Theme.of(context).textTheme.titleLarge),
          onTap: onTap,
        ),
      );
}
