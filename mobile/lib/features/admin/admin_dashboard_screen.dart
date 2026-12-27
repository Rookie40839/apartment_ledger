import 'package:fl_chart/fl_chart.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/role.dart';
import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/amount_text.dart';
import '../../shared/async_body.dart';
import '../../shared/chrome.dart';
import '../../shared/hero_card.dart';
import '../../shared/motion.dart';
import '../../shared/page_header.dart';
import '../../shared/quick_actions.dart';
import '../../shared/stat_tile.dart';
import '../auth/session_provider.dart';
import '../notifications/notifications_repository.dart';
import 'accounting/accounting_repository.dart';
import 'admin_dashboard_repository.dart';
import 'settings/settings_repository.dart';

export '../../shared/amount_text.dart' show compactRupees;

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
            ref.invalidate(expenseCategoriesProvider);
            await ref.read(adminDashboardProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: staggered([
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
              CollapsingTitleWatcher(title: 'Dashboard', child: _CollectionHero(d: d)),
              const SizedBox(height: 12),
              _StatGrid(d: d),
              const SizedBox(height: 2),
              _TrendCard(points: d.collectionTrend),
              const SizedBox(height: 12),
              _AgeingCard(ageing: d.ageing),
              const SizedBox(height: 12),
              _ExpensesCard(d: d),
              const SizedBox(height: 12),
              _PendingActions(d: d, role: role),
              const SizedBox(height: 14),
              const SectionHeader('Quick actions'),
              QuickActions(quickActionsFor(role, context), columns: 3),
              const SizedBox(height: 12),
              const AdStrip(placement: AdPlacement.bottom, screen: 'HOME'),
            ]),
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
    if (staffWrite)
      QuickAction(LucideIcons.receiptText, 'Generate bills', () => context.go('/admin/billing'), tone: QuickTone.green),
    if (r.canManageCommunity)
      QuickAction(LucideIcons.megaphone, 'Post notice', () => context.go('/admin/more/community'), tone: QuickTone.blue),
    if (r.canManageCommunity)
      QuickAction(LucideIcons.calendarDays, 'Schedule meeting', () => context.go('/admin/more/community'),
          tone: QuickTone.ink),
    if (staffWrite)
      QuickAction(LucideIcons.wallet, 'Record expense', () => context.go('/admin/more/expenses'), tone: QuickTone.amber),
    if (staffWrite)
      QuickAction(LucideIcons.plus, 'Record payment', () => context.go('/admin/billing'), tone: QuickTone.green),
    if (r.canManageCommunity)
      QuickAction(LucideIcons.users, 'Manage residents', () => context.go('/admin/residents'), tone: QuickTone.violet),
    QuickAction(LucideIcons.history, 'Audit log', () => context.go('/admin/more/audit'), tone: QuickTone.blue),
    QuickAction(LucideIcons.layoutGrid, 'All tools', () => context.go('/admin/more'), tone: QuickTone.green),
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
        compact: true,
        subLine: 'No bills for this month yet.',
        linkText: 'Open billing',
        onLink: () => context.go('/admin/billing'),
      );
    }
    final behind = d.flatsBehind == 1 ? '1 flat is behind' : '${d.flatsBehind} flats are behind';
    return HeroCard(
      eyebrow: '$month · Collections',
      amountPaise: d.monthCollectedPaise,
      compact: true,
      trailing: 'of ${compactRupees(d.monthBilledPaise)}',
      progress: share,
      subLine: '${(share * 100).floor()}% collected · $behind',
      linkText: 'Open collection report',
      onLink: () => context.go('/admin/ledger'),
    );
  }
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
    final month = DateFormat('MMM').format(DateTime.now());
    return Column(children: [
      row(
        StatTile(
          label: 'Overdue',
          value: AmountText(d.totalOverdueAmount,
              fontSize: 24, color: AppColors.danger, fontWeight: FontWeight.w700, compact: true, currencyScale: 0.85),
          caption: d.flatsBehind == 1 ? '1 flat behind' : '${d.flatsBehind} flats behind',
        ),
        StatTile(
          label: 'Open complaints',
          value: StatCount(d.openComplaints),
          caption: d.unassignedComplaints == 0 ? 'All assigned' : '${d.unassignedComplaints} not assigned',
          onTap: () => context.go('/admin/helpdesk'),
        ),
      ),
      row(
        StatTile(
          label: 'Total residents',
          value: StatCount(d.activeResidents),
          caption: d.totalFlats == 1 ? 'in 1 flat' : 'in ${d.totalFlats} flats',
        ),
        StatTile(
          label: 'Expenses · $month',
          value: AmountText(d.expensesThisMonthPaise,
              fontSize: 24, fontWeight: FontWeight.w700, compact: true, currencyScale: 0.85),
          caption: 'Last month ${compactRupees(d.expensesLastMonthPaise)}',
        ),
      ),
    ]);
  }
}

/// Tones for the small icon squares in lists such as Pending actions.
(Color, Color) _tileColors(PillTone t) => StatusPill.colors(t);

/// One row of a list card: a tinted icon square, a title, a muted line and a chevron.
class ActionRow extends StatelessWidget {
  const ActionRow({
    super.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    this.tone = PillTone.amber,
    this.onTap,
    this.divider = true,
  });
  final IconData icon;
  final String title;
  final String subtitle;
  final PillTone tone;
  final VoidCallback? onTap;
  final bool divider;

  @override
  Widget build(BuildContext context) {
    final (bg, fg) = _tileColors(tone);
    return InkWell(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 12),
        decoration: divider
            ? const BoxDecoration(border: Border(top: BorderSide(color: AppColors.border, width: 0.8)))
            : null,
        child: Row(children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(10)),
            child: Icon(icon, size: 18, color: fg),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(title, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600, color: AppColors.text)),
              const SizedBox(height: 2),
              Text(subtitle, style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
            ]),
          ),
          if (onTap != null) const Icon(LucideIcons.chevronRight, size: 18, color: AppColors.text),
        ]),
      ),
    );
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
    final items = <({IconData icon, PillTone tone, String title, String subtitle, VoidCallback? onTap})>[
      if (d.billsNotGenerated > 0)
        (
          icon: LucideIcons.receiptText,
          tone: PillTone.amber,
          title: n(d.billsNotGenerated, 'bill not generated', 'bills not generated'),
          subtitle: 'Generate this month\'s maintenance bills',
          onTap: () => context.go('/admin/billing'),
        ),
      if (d.unassignedComplaints > 0)
        (
          icon: LucideIcons.pencil,
          tone: PillTone.red,
          title: n(d.unassignedComplaints, 'unassigned complaint', 'unassigned complaints'),
          subtitle: 'Open or in progress with nobody assigned',
          onTap: () => context.go('/admin/helpdesk'),
        ),
      if (d.submittedPayments > 0)
        (
          icon: LucideIcons.badgeCheck,
          tone: PillTone.green,
          title: 'Payments to confirm (${d.submittedPayments})',
          subtitle: 'Residents paid and entered the UTR',
          onTap: () => context.go('/admin/billing?tab=payments'),
        ),
      if (d.flaggedPayments > 0)
        (
          icon: LucideIcons.flag,
          tone: PillTone.red,
          title: n(d.flaggedPayments, 'flagged payment', 'flagged payments'),
          subtitle: 'Held for review in Billing › Payments',
          onTap: () => context.go('/admin/billing?tab=payments'),
        ),
      if (d.pendingApprovalCount > 0)
        (
          icon: LucideIcons.userCheck,
          tone: PillTone.blue,
          title: n(d.pendingApprovalCount, 'registration waiting', 'registrations waiting'),
          subtitle: canApprove ? 'Approve or reject' : 'Society admins approve these',
          onTap: canApprove ? () => context.go('/admin/more/approvals') : null,
        ),
    ];
    return AppCard(
      padding: const EdgeInsets.fromLTRB(16, 14, 16, 4),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(children: [
          const Expanded(
            child: Text('Pending actions',
                style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
          ),
          Text('${d.pendingActionCount}', style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
        ]),
        const SizedBox(height: 8),
        if (items.isEmpty)
          const Padding(
            padding: EdgeInsets.only(bottom: 14),
            child: Text('Nothing needs your attention right now.', style: TextStyle(color: AppColors.textMuted)),
          )
        else
          for (var i = 0; i < items.length; i++)
            ActionRow(
              icon: items[i].icon,
              tone: items[i].tone,
              title: items[i].title,
              subtitle: items[i].subtitle,
              onTap: items[i].onTap,
              divider: i > 0,
            ),
      ]),
    );
  }
}

class _ChartCard extends StatelessWidget {
  const _ChartCard({required this.title, required this.child, this.legend, this.trailing});
  final String title;
  final Widget child;
  final Widget? legend;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) => AppCard(
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: Text(title,
                  style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700, color: AppColors.text)),
            ),
            if (trailing != null) trailing!,
          ]),
          if (legend != null) ...[const SizedBox(height: 8), legend!],
          const SizedBox(height: 12),
          child,
        ]),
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
      Flexible(child: Text(label, style: const TextStyle(fontSize: 12, color: AppColors.textMuted))),
    ]);

const _muted = TextStyle(fontSize: 11, color: AppColors.textMuted);

class _TrendCard extends StatelessWidget {
  const _TrendCard({required this.points});
  final List<TrendPoint> points;

  @override
  Widget build(BuildContext context) {
    final hasData = points.any((p) => p.expectedPaise > 0 || p.collectedPaise > 0);
    final top = points.fold<int>(0, (m, p) => [m, p.expectedPaise, p.collectedPaise].reduce((a, b) => a > b ? a : b));
    return _ChartCard(
      title: 'Collection trend',
      trailing: hasData ? Text(top >= 10000000 ? '₹ lakh' : '₹', style: _muted) : null,
      legend: hasData
          ? Wrap(spacing: 14, children: [_dot(const Color(0xFFD5DDD8), 'Expected'), _dot(AppColors.action, 'Collected')])
          : null,
      child: !hasData
          ? const _Empty('No bills in the last 6 months.')
          : SizedBox(
              height: 190,
              child: BarChart(
                duration: Motion.enabled(context) ? const Duration(milliseconds: 600) : Duration.zero,
                key: const Key('collectionTrendChart'),
                BarChartData(
                  alignment: BarChartAlignment.spaceAround,
                  gridData: FlGridData(
                    drawVerticalLine: false,
                    getDrawingHorizontalLine: (_) => const FlLine(color: Color(0xFFEDF1EE), strokeWidth: 1),
                  ),
                  borderData: FlBorderData(show: false),
                  barTouchData: BarTouchData(enabled: false),
                  titlesData: FlTitlesData(
                    leftTitles: AxisTitles(
                      sideTitles: SideTitles(
                        showTitles: true,
                        reservedSize: 40,
                        getTitlesWidget: (value, meta) => value == meta.max && meta.max % meta.appliedInterval != 0
                            ? const SizedBox.shrink()
                            : Text(compactRupees((value * 100).round()).replaceAll('.0', ''), style: _muted),
                      ),
                    ),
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
                        BarChartRodData(
                            toY: points[i].expectedPaise / 100,
                            color: const Color(0xFFD5DDD8),
                            width: 8,
                            borderRadius: const BorderRadius.vertical(top: Radius.circular(3))),
                        BarChartRodData(
                            toY: points[i].collectedPaise / 100,
                            color: AppColors.action,
                            width: 8,
                            borderRadius: const BorderRadius.vertical(top: Radius.circular(3))),
                      ]),
                  ],
                ),
              ),
            ),
    );
  }
}

const _ageingColors = [AppColors.action, Color(0xFFE5B547), Color(0xFFE0773A), Color(0xFFC0392B)];

class _AgeingCard extends StatelessWidget {
  const _AgeingCard({required this.ageing});
  final Ageing ageing;

  @override
  Widget build(BuildContext context) {
    final buckets = ageing.buckets;
    return _ChartCard(
      title: 'Outstanding by ageing',
      trailing: ageing.total > 0 ? Text(compactRupees(ageing.total), style: _muted) : null,
      child: ageing.total <= 0
          ? const _Empty('Nothing is overdue.')
          : Column(children: [
              Center(
                child: SizedBox(
                  width: 180,
                  height: 180,
                  child: TweenAnimationBuilder<double>(
                    tween: Tween(begin: Motion.enabled(context) ? 0 : 1, end: 1),
                    duration: const Duration(milliseconds: 900),
                    curve: Curves.easeOutCubic,
                    builder: (context, t, _) => Transform.rotate(
                      angle: (1 - t) * -1.2,
                      child: Opacity(
                        opacity: t.clamp(0, 1),
                        child: PieChart(
                          key: const Key('ageingChart'),
                          PieChartData(
                            sectionsSpace: 0,
                            centerSpaceRadius: 54,
                            startDegreeOffset: -90,
                            pieTouchData: PieTouchData(enabled: false),
                            sections: [
                              for (var i = 0; i < buckets.length; i++)
                                if (buckets[i].$2 > 0)
                                  PieChartSectionData(
                                      value: buckets[i].$2.toDouble(),
                                      color: _ageingColors[i],
                                      radius: 30 * t,
                                      showTitle: false),
                            ],
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 14),
              for (var i = 0; i < buckets.length; i++)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: 3),
                  child: Row(children: [
                    Expanded(child: _dot(_ageingColors[i], buckets[i].$1)),
                    AmountText(buckets[i].$2, fontSize: 13, fontWeight: FontWeight.w600),
                  ]),
                ),
            ]),
    );
  }
}

/// ADM-01 "Expenses this month": spend per category against its budget, from the categories
/// list (FT2). Without access to it, or with no categories, the society total against the
/// summed budget is shown instead.
class _ExpensesCard extends ConsumerWidget {
  const _ExpensesCard({required this.d});
  final AdminDashboard d;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final cats = (ref.watch(expenseCategoriesProvider).valueOrNull ?? const <ExpenseCategory>[])
        .where((c) => c.spentThisMonthPaise > 0 || (c.monthlyBudgetPaise ?? 0) > 0)
        .toList()
      ..sort((a, b) => b.spentThisMonthPaise.compareTo(a.spentThisMonthPaise));
    if (cats.isEmpty) return _BudgetCard(d: d);
    final over = cats.where((c) => c.overBudget).toList();
    final top = cats.fold<int>(1, (m, c) => c.spentThisMonthPaise > m ? c.spentThisMonthPaise : m);
    return _ChartCard(
      title: 'Expenses this month',
      trailing: over.isEmpty
          ? null
          : StatusPill(over.length == 1 ? '${over.first.name} over budget' : '${over.length} over budget',
              tone: PillTone.amber),
      child: Column(children: [
        for (final c in cats)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Row(children: [
                Expanded(child: Text(c.name, style: const TextStyle(fontSize: 13, color: AppColors.text))),
                Text(formatRupeesMono(c.spentThisMonthPaise),
                    style: const TextStyle(fontFamily: AppFonts.mono, fontSize: 12.5, color: AppColors.text)),
              ]),
              const SizedBox(height: 6),
              AnimatedBar(
                value: (c.monthlyBudgetPaise ?? 0) > 0
                    ? (c.spentThisMonthPaise / c.monthlyBudgetPaise!).clamp(0, 1).toDouble()
                    : c.spentThisMonthPaise / top,
                color: c.overBudget ? const Color(0xFFB0700E) : AppColors.action,
                background: const Color(0xFFEDF1EE),
                height: 4,
              ),
            ]),
          ),
      ]),
    );
  }
}

/// "₹1,86,000" without paise, for the expense rows.
String formatRupeesMono(int paise) {
  final p = AmountText.parts(paise);
  return '${p.sign}₹${p.rupees}';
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
              AnimatedBar(
                value: (d.expensesThisMonthPaise / budget).clamp(0, 1).toDouble(),
                height: 8,
                background: AppColors.actionSoft,
                color: over ? AppColors.danger : AppColors.action,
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
