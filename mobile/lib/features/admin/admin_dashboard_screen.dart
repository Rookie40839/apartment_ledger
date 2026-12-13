import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/money.dart';
import '../../core/theme.dart';
import '../../shared/async_body.dart';
import '../account/profile_screen.dart';
import '../auth/session_provider.dart';
import '../notifications/notification_bell.dart';
import '../notifications/notifications_repository.dart';
import 'admin_dashboard_repository.dart';

class AdminDashboardScreen extends ConsumerWidget {
  const AdminDashboardScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final canApprove = ref.watch(sessionProvider).valueOrNull?.role.canApproveRegistrations ?? false;
    return Scaffold(
      appBar: AppBar(
        title: const Text('Dashboard'),
        actions: [
          const NotificationBell(path: '/admin/notifications'),
          const ProfileButton(home: '/admin'),
        ],
      ),
      body: AsyncBody<AdminDashboard>(
        value: ref.watch(adminDashboardProvider),
        onRetry: () => ref.invalidate(adminDashboardProvider),
        data: (d) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(adminDashboardProvider);
            ref.invalidate(unreadCountProvider);
            await ref.read(adminDashboardProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.all(16),
            children: [
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(20),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    const Text('Overdue amount', style: TextStyle(color: AppColors.neutral500)),
                    const SizedBox(height: 4),
                    Text(formatPaise(d.totalOverdueAmount), style: Theme.of(context).textTheme.headlineMedium),
                  ]),
                ),
              ),
              const SizedBox(height: 12),
              _Stat(Icons.apartment, 'Flats', d.totalFlats),
              _Stat(Icons.people_outline, 'Active residents', d.activeResidents),
              _Stat(Icons.support_agent, 'Open complaints', d.openComplaints, onTap: () => context.go('/admin/helpdesk')),
              _Stat(Icons.how_to_reg_outlined, 'Pending approvals', d.pendingApprovalCount,
                  onTap: canApprove ? () => context.go('/admin/more/approvals') : null),
            ],
          ),
        ),
      ),
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat(this.icon, this.label, this.count, {this.onTap});
  final IconData icon;
  final String label;
  final int count;
  final VoidCallback? onTap;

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
