import 'package:fl_chart/fl_chart.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/amount_text.dart';
import '../../shared/async_body.dart';
import '../../shared/eyebrow_label.dart';
import '../../shared/hero_card.dart';
import '../../shared/page_header.dart';
import '../../shared/quick_actions.dart';
import '../../shared/stat_tile.dart';
import '../auth/session_provider.dart';
import '../notifications/notifications_repository.dart';
import 'admin_dashboard_repository.dart';
import 'settings/settings_repository.dart';

/// DS4 (ADM-01): collection hero, stat tiles, pending actions, collection trend, ageing donut,
/// expenses against budget, and quick actions limited to what the role may do. Every figure
/// comes from the server; with no data each part shows an empty state, never sample numbers.
class AdminDashboardScreen extends ConsumerWidget {
  const AdminDashboardScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final role = ref.watch(sessionProvider).valueOrNull?.role;
    final cannotBePaid = ref.watch(societyCanBePaidProvider).valueOrNull == false;
    return Scaffold(
      body: AsyncBody<AdminDashboard>(
        value: ref.watch(adminDashboardProvider),
        onRetry: () => ref.invalidate(adminDashboardProvider),
        data: (d) => RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(adminDashboardProvider);
            ref.invalidate(unreadCountProvider);
            ref.invalidate(societyCanBePaidProvider);
            await ref.read(adminDashboardProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              const AdStrip(placement: AdPlacement.top, screen: 'HOME'),
              const SizedBox(height: 6),
              if (cannotBePaid)
                NavCard(
                  icon: Icons.warning_amber_outlined,
                  title: 'Residents cannot pay yet',
                  subtitle: (role?.canEditPaymentDetails ?? false)
                      ? 'No UPI ID or bank account is saved. Add one'
                      : 'No UPI ID or bank account is saved. Ask a society admin to add one',
                  onTap: (role?.canEditPaymentDetails ?? false) ? () => context.go('/admin/more/payment-details') : null,
                ),
              _CollectionHero(d: d),
              const SizedBox(height: 12),
              _StatGrid(d: d),
              const SizedBox(height: 12),
              _PendingActions(d: d, role: role),
              const SizedBox(height: 12),
              _TrendCard(points: d.collectionTrend),
              const SizedBox(height: 12),
              _AgeingCard(ageing: d.ageing),
              const SizedBox(height: 12),
              _BudgetCard(d: d),
              const SizedBox(height: 18),
              const EyebrowLabel('Quick actions'),
              const SizedBox(height: 8),
              QuickActions(quickActionsFor(role, context), columns: 3),
              const SizedBox(height: 8),
              const AdStrip(placement: AdPlacement.bottom, screen: 'HOME'),
            ],
          ),
        ),
      ),
    );
  }
}

/// The shortcuts a role may use: money writes for everyone but auditors (the server allows
/// SUPER_ADMIN, ADMIN and ACCOUNTANT), community and residents for society admins only.
List<QuickAction> quickActionsFor(AppRole? role, BuildContext context) {
  final r = role ?? AppRole.auditor;
  final staffWrite = r.isStaff && r.canWrite;
  return [
    if (staffWrite) QuickAction(Icons.receipt_long_outlined, 'Generate bills', () => context.go('/admin/billing')),
    if (staffWrite) QuickAction(Icons.payments_outlined, 'Record payment', () => context.go('/admin/billing')),
    if (staffWrite) QuickAction(Icons.account_balance_wallet_outlined, 'Record expense', () => context.go('/admin/more/expenses')),
    if (r.canManageCommunity) QuickAction(Icons.campaign_outlined, 'Post notice', () => context.go('/admin/more/community')),
    if (r.canManageCommunity) QuickAction(Icons.people_outline, 'Manage residents', () => context.go('/admin/residents')),
    QuickAction(Icons.history, 'Audit log', () => context.go('/admin/more/audit')),
    QuickAction(Icons.apps, 'All tools', () => context.go('/admin/more')),
  ];
}

class _CollectionHero extends StatelessWidget {
  const _CollectionHero({required this.d});
  final AdminDashboard d;

  @override
  Widget build(BuildContext context) {
    final month = DateFormat('MMMM y').format(DateTime.now());
    final share = d.collectedShare;
    if (share == null) {
      return HeroCard(
        eyebrow: '$month · Collections',
        amountPaise: 0,
        subLine: 'No bills for this month yet.',
        linkText: 'Open billing',
        onLink: () => context.go('/admin/billing'),
      );
    }
    final behind = d.flatsBehind == 1 ? '1 flat is behind' : '${d.flatsBehind} flats are behind';
    return HeroCard(
      eyebrow: '$month · Collections',
      amountPaise: d.monthCollectedPaise,
      trailing: 'of ${compactRupees(d.monthBilledPaise)}',
      progress: share,
      subLine: '${(share * 100).floor()}% collected · $behind',
      linkText: 'Open collection report',
      onLink: () => context.go('/admin/ledger'),
    );
  }
}

/// "₹24.6L", "₹3.4K", "₹950": short rupee amounts for chart labels and trailing text.
String compactRupees(int paise) {
  final rupees = paise / 100;
  if (rupees >= 10000000) return '₹${(rupees / 10000000).toStringAsFixed(1)}Cr';
  if (rupees >= 100000) return '₹${(rupees / 100000).toStringAsFixed(1)}L';
  if (rupees >= 1000) return '₹${(rupees / 1000).toStringAsFixed(1)}K';
  return '₹${rupees.round()}';
}

class _StatGrid extends StatelessWidget {
  const _StatGrid({required this.d});
  final AdminDashboard d;

  @override
  Widget build(BuildContext context) {
    Widget row(Widget a, Widget b) => Padding(
          padding: const EdgeInsets.only(bottom: 10),
          child: IntrinsicHeight(
            child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Expanded(child: a),
              const SizedBox(width: 10),
              Expanded(child: b),
            ]),
          ),
        );
    return Column(children: [
      row(
        StatTile(
          label: 'Outstanding',
          value: AmountText(d.totalOverdueAmount, fontSize: 24, color: AppColors.danger, fontWeight: FontWeight.w700),
          caption: d.flatsBehind == 1 ? '1 flat behind' : '${d.flatsBehind} flats behind',
        ),
        StatTile(
          label: 'Open complaints',
          value: Text('${d.openComplaints}'),
          onTap: () => context.go('/admin/helpdesk'),
        ),
      ),
      row(
        StatTile(
          label: 'Active residents',
          value: Text('${d.activeResidents}'),
          caption: d.totalFlats == 1 ? 'in 1 flat' : 'in ${d.totalFlats} flats',
        ),
        StatTile(
          label: 'Expenses this month',
          value: AmountText(d.expensesThisMonthPaise, fontSize: 24, fontWeight: FontWeight.w700),
          caption: 'Last month ${compactRupees(d.expensesLastMonthPaise)}',
        ),
      ),
    ]);
  }
}

class _PendingActions extends StatelessWidget {
  const _PendingActions({required this.d, required this.role});
  final AdminDashboard d;
  final AppRole? role;

  @override
  Widget build(BuildContext context) {
    String n(int count, String one, String many) => count == 1 ? '1 $one' : '$count $many';
    final canApprove = role?.canApproveRegistrations ?? false;
    final items = <Widget>[
      if (d.billsNotGenerated > 0)
        NavCard(
          icon: Icons.receipt_long_outlined,
          title: n(d.billsNotGenerated, 'flat has no bill this month', 'flats have no bill this month'),
          subtitle: 'Generate this month\'s maintenance bills',
          onTap: () => context.go('/admin/billing'),
        ),
      if (d.unassignedComplaints > 0)
        NavCard(
          icon: Icons.support_agent_outlined,
          title: n(d.unassignedComplaints, 'unassigned complaint', 'unassigned complaints'),
          subtitle: 'Open or in progress with nobody assigned',
          onTap: () => context.go('/admin/helpdesk'),
        ),
      if (d.submittedPayments > 0)
        NavCard(
          icon: Icons.fact_check_outlined,
          title: 'Payments to confirm (${d.submittedPayments})',
          subtitle: 'Residents paid and entered the UTR',
          onTap: () => context.go('/admin/billing?tab=payments'),
        ),
      if (d.flaggedPayments > 0)
        NavCard(
          icon: Icons.flag_outlined,
          title: n(d.flaggedPayments, 'flagged payment', 'flagged payments'),
          subtitle: 'Held for review in Billing › Payments',
          onTap: () => context.go('/admin/billing'),
        ),
      if (d.pendingApprovalCount > 0)
        NavCard(
          icon: Icons.how_to_reg_outlined,
          title: n(d.pendingApprovalCount, 'registration waiting', 'registrations waiting'),
          subtitle: canApprove ? 'Approve or reject' : 'Society admins approve these',
          onTap: canApprove ? () => context.go('/admin/more/approvals') : null,
        ),
    ];
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      Row(children: [
        const Expanded(child: EyebrowLabel('Pending actions')),
        Text('${d.pendingActionCount}', style: const TextStyle(color: AppColors.textMuted)),
      ]),
      const SizedBox(height: 8),
      if (items.isEmpty)
        const Card(
          child: Padding(
            padding: EdgeInsets.all(16),
            child: Text('Nothing needs your attention right now.', style: TextStyle(color: AppColors.textMuted)),
          ),
        )
      else
        ...items,
    ]);
  }
}

class _ChartCard extends StatelessWidget {
  const _ChartCard({required this.title, required this.child, this.legend});
  final String title;
  final Widget child;
  final Widget? legend;

  @override
  Widget build(BuildContext context) => Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(title, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
            if (legend != null) ...[const SizedBox(height: 6), legend!],
            const SizedBox(height: 12),
            child,
          ]),
        ),
      );
}

class _Empty extends StatelessWidget {
  const _Empty(this.text);
  final String text;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 16),
        child: Text(text, style: const TextStyle(color: AppColors.textMuted)),
      );
}

Widget _dot(Color c, String label) => Row(mainAxisSize: MainAxisSize.min, children: [
      Container(width: 10, height: 10, decoration: BoxDecoration(color: c, borderRadius: BorderRadius.circular(3))),
      const SizedBox(width: 6),
      Text(label, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
    ]);

class _TrendCard extends StatelessWidget {
  const _TrendCard({required this.points});
  final List<TrendPoint> points;

  @override
  Widget build(BuildContext context) {
    final hasData = points.any((p) => p.expectedPaise > 0 || p.collectedPaise > 0);
    return _ChartCard(
      title: 'Collection trend',
      legend: hasData
          ? Wrap(spacing: 14, children: [_dot(AppColors.border, 'Expected'), _dot(AppColors.action, 'Collected')])
          : null,
      child: !hasData
          ? const _Empty('No bills in the last 6 months.')
          : SizedBox(
              height: 170,
              child: BarChart(
                key: const Key('collectionTrendChart'),
                BarChartData(
                  alignment: BarChartAlignment.spaceAround,
                  gridData: const FlGridData(show: false),
                  borderData: FlBorderData(show: false),
                  barTouchData: BarTouchData(enabled: false),
                  titlesData: FlTitlesData(
                    leftTitles: const AxisTitles(sideTitles: SideTitles(showTitles: false)),
                    rightTitles: const AxisTitles(sideTitles: SideTitles(showTitles: false)),
                    topTitles: const AxisTitles(sideTitles: SideTitles(showTitles: false)),
                    bottomTitles: AxisTitles(
                      sideTitles: SideTitles(
                        showTitles: true,
                        reservedSize: 22,
                        getTitlesWidget: (value, meta) {
                          final i = value.toInt();
                          if (i < 0 || i >= points.length) return const SizedBox.shrink();
                          return Padding(
                            padding: const EdgeInsets.only(top: 4),
                            child: Text(DateFormat('MMM').format(points[i].month),
                                style: const TextStyle(fontSize: 11, color: AppColors.textMuted)),
                          );
                        },
                      ),
                    ),
                  ),
                  barGroups: [
                    for (var i = 0; i < points.length; i++)
                      BarChartGroupData(x: i, barsSpace: 3, barRods: [
                        BarChartRodData(toY: points[i].expectedPaise / 100, color: AppColors.border, width: 9),
                        BarChartRodData(toY: points[i].collectedPaise / 100, color: AppColors.action, width: 9),
                      ]),
                  ],
                ),
              ),
            ),
    );
  }
}

const _ageingColors = [AppColors.warning, Color(0xFFD08A3A), AppColors.danger, AppColors.overdue];

class _AgeingCard extends StatelessWidget {
  const _AgeingCard({required this.ageing});
  final Ageing ageing;

  @override
  Widget build(BuildContext context) {
    final buckets = ageing.buckets;
    return _ChartCard(
      title: 'Overdue ageing',
      child: ageing.total <= 0
          ? const _Empty('Nothing is overdue.')
          : Row(children: [
              SizedBox(
                width: 120,
                height: 120,
                child: PieChart(
                  key: const Key('ageingChart'),
                  PieChartData(
                    sectionsSpace: 2,
                    centerSpaceRadius: 32,
                    pieTouchData: PieTouchData(enabled: false),
                    sections: [
                      for (var i = 0; i < buckets.length; i++)
                        if (buckets[i].$2 > 0)
                          PieChartSectionData(value: buckets[i].$2.toDouble(), color: _ageingColors[i], radius: 24, showTitle: false),
                    ],
                  ),
                ),
              ),
              const SizedBox(width: 16),
              Expanded(
                child: Column(children: [
                  for (var i = 0; i < buckets.length; i++)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 3),
                      child: Row(children: [
                        Expanded(child: _dot(_ageingColors[i], buckets[i].$1)),
                        AmountText(buckets[i].$2, fontSize: 13, fontWeight: FontWeight.w600),
                      ]),
                    ),
                ]),
              ),
            ]),
    );
  }
}

class _BudgetCard extends StatelessWidget {
  const _BudgetCard({required this.d});
  final AdminDashboard d;

  @override
  Widget build(BuildContext context) {
    final budget = d.monthlyBudgetPaise;
    final over = budget != null && budget > 0 && d.expensesThisMonthPaise > budget;
    return _ChartCard(
      title: 'Expenses vs budget',
      child: budget == null || budget <= 0
          ? Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              AmountText(d.expensesThisMonthPaise, fontSize: 20, fontWeight: FontWeight.w700),
              const _Empty('No monthly budget is set. Add budgets to expense categories to track them here.'),
            ])
          : Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
                AmountText(d.expensesThisMonthPaise,
                    fontSize: 20, fontWeight: FontWeight.w700, color: over ? AppColors.danger : AppColors.text),
                const SizedBox(width: 6),
                Text('of ${compactRupees(budget)}', style: const TextStyle(color: AppColors.textMuted)),
              ]),
              const SizedBox(height: 10),
              ClipRRect(
                borderRadius: BorderRadius.circular(AppRadii.pill),
                child: LinearProgressIndicator(
                  value: (d.expensesThisMonthPaise / budget).clamp(0, 1).toDouble(),
                  minHeight: 8,
                  backgroundColor: AppColors.actionSoft,
                  color: over ? AppColors.danger : AppColors.action,
                ),
              ),
              if (over) ...[
                const SizedBox(height: 10),
                Container(
                  padding: const EdgeInsets.all(10),
                  decoration: BoxDecoration(color: AppColors.dangerSoft, borderRadius: BorderRadius.circular(AppRadii.input)),
                  child: const Text('Over budget this month.',
                      style: TextStyle(color: AppColors.danger, fontWeight: FontWeight.w600)),
                ),
              ],
            ]),
    );
  }
}
