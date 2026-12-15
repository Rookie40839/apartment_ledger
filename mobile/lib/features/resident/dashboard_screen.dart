import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/async_body.dart';
import '../../shared/eyebrow_label.dart';
import '../../shared/hero_card.dart';
import '../../shared/page_header.dart';
import '../../shared/quick_actions.dart';
import '../../shared/stat_tile.dart';
import '../account/profile_repository.dart';
import '../notifications/notifications_repository.dart';
import 'dashboard_repository.dart';
import 'dues/dues_repository.dart';
import 'dues/dues_screen.dart' show monthLabel;
import 'dues/utr_payment.dart';

/// DS3 (RES-01): welcome line, what is owed (overdue first), apartment code, shortcuts
/// (Community and Documents live here now), next meeting with my RSVP, latest notices.
class ResidentDashboardScreen extends ConsumerWidget {
  const ResidentDashboardScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final value = ref.watch(residentDashboardProvider);
    final profile = ref.watch(profileProvider).valueOrNull; // only for the greeting
    // Only for the "payment submitted" lines: if these fail, Home still shows what is owed.
    final bills = ref.watch(billsProvider).valueOrNull ?? const <Bill>[];
    final payments = ref.watch(paymentsProvider).valueOrNull ?? const <Payment>[];
    return Scaffold(
      body: AsyncBody<ResidentDashboard>(
        value: value,
        onRetry: () => ref.invalidate(residentDashboardProvider),
        data: (d) => RefreshIndicator(
          onRefresh: () {
            ref.invalidate(unreadCountProvider);
            ref.invalidate(billsProvider);
            ref.invalidate(paymentsProvider);
            return ref.refresh(residentDashboardProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: [
              const AdStrip(placement: AdPlacement.top, screen: 'HOME'),
              const SizedBox(height: 6),
              PageHeader(
                title: welcomeLine(profile?.fullName),
                subtitle: [
                  if (d.flatLabel != null) 'Flat ${d.flatLabel}',
                  if (profile?.societyName != null) profile!.societyName!,
                ].join(' · ').ifEmpty(null),
              ),
              _DuesHero(d: d),
              for (final b in bills.where((b) => b.isPayable))
                if (billSubmission(b.id, payments) case final s?)
                  Padding(
                    padding: const EdgeInsets.only(top: 12),
                    child: NavCard(
                      icon: s.isWaiting ? Icons.hourglass_top_outlined : Icons.error_outline,
                      title: s.label,
                      subtitle: '${monthLabel(b.billingMonth)} bill · '
                          '${s.isWaiting ? 'your committee will confirm it' : 'check it and submit again'}',
                      onTap: () => context.go('/resident/dues/bill/${b.id}'),
                    ),
                  ),
              if (d.aptCode != null) ...[
                const SizedBox(height: 12),
                _AptCodeCard(aptCode: d.aptCode!, flatLabel: d.flatLabel),
              ],
              const SizedBox(height: 16),
              QuickActions([
                QuickAction(Icons.payments_outlined, 'Pay dues', () => context.go('/resident/dues')),
                QuickAction(Icons.edit_outlined, 'Raise complaint', () => context.go('/resident/helpdesk/new')),
                QuickAction(Icons.description_outlined, 'Documents', () => context.go('/resident/documents')),
                QuickAction(Icons.forum_outlined, 'Community', () => context.go('/resident/community')),
              ]),
              const SizedBox(height: 16),
              Row(children: [
                Expanded(
                  child: StatTile(
                    label: 'Open complaints',
                    value: Text('${d.pendingComplaints}'),
                    onTap: () => context.go('/resident/helpdesk'),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: StatTile(
                    label: 'Upcoming meetings',
                    value: Text('${d.upcomingMeetings}'),
                    onTap: () => context.go('/resident/community'),
                  ),
                ),
              ]),
              if (d.nextMeeting != null) ...[
                const SizedBox(height: 18),
                const EyebrowLabel('Next meeting'),
                const SizedBox(height: 8),
                _MeetingCard(m: d.nextMeeting!, onTap: () => context.go('/resident/community')),
              ],
              const SizedBox(height: 18),
              EyebrowLabel('Latest notices · ${d.unreadNotices} active'),
              const SizedBox(height: 8),
              if (d.latestNotices.isEmpty)
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 8),
                  child: Text('No notices right now.', style: TextStyle(color: AppColors.textMuted)),
                )
              else
                for (final n in d.latestNotices)
                  NavCard(
                    icon: n.urgent ? Icons.priority_high : Icons.campaign_outlined,
                    title: n.title,
                    subtitle: [if (n.urgent) 'Urgent', DateFormat('d MMM').format(n.createdAt)].join(' · '),
                    onTap: () => context.go('/resident/community'),
                  ),
              const AdStrip(placement: AdPlacement.bottom, screen: 'HOME'),
            ],
          ),
        ),
      ),
    );
  }
}

/// "Welcome back, Priya!", or without a name while the profile loads.
String welcomeLine(String? fullName) {
  final first = (fullName ?? '').trim().split(RegExp(r'\s+')).first;
  return first.isEmpty ? 'Welcome back!' : 'Welcome back, $first!';
}

extension on String {
  String? ifEmpty(String? other) => isEmpty ? other : this;
}

class _DuesHero extends StatelessWidget {
  const _DuesHero({required this.d});
  final ResidentDashboard d;

  @override
  Widget build(BuildContext context) {
    final oldest = d.oldestOverdueBill;
    if (d.overdueAmountPaise > 0 && oldest != null) {
      final month = DateFormat('MMMM').format(oldest.billingMonth);
      final due = DateFormat('d MMM').format(oldest.dueDate);
      final more = d.overdueBillCount > 1 ? ' ${d.overdueBillCount} bills are overdue in all.' : '';
      return HeroCard(
        overdue: true,
        eyebrow: 'Overdue · pay today',
        amountPaise: d.overdueAmountPaise,
        subLine: 'Your $month bill was due on $due.$more',
        linkText: 'Pay now',
        onLink: () => context.go('/resident/dues/bill/${oldest.billId}'),
      );
    }
    if (d.totalUnpaidAmount > 0) {
      return HeroCard(
        eyebrow: 'Amount due',
        amountPaise: d.totalUnpaidAmount,
        subLine: 'Nothing is overdue yet.',
        linkText: 'View and pay',
        onLink: () => context.go('/resident/dues'),
      );
    }
    return const HeroCard(eyebrow: 'Amount due', amountPaise: 0, subLine: "You're all paid up.");
  }
}

class _AptCodeCard extends StatelessWidget {
  const _AptCodeCard({required this.aptCode, this.flatLabel});
  final String aptCode;
  final String? flatLabel;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(18),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadii.card),
        gradient: const LinearGradient(colors: [AppColors.forest, AppColors.forestDark]),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const EyebrowLabel('Your apartment code', color: Color(0xCCFFFFFF)),
        const SizedBox(height: 10),
        SelectableText(aptCode,
            style: const TextStyle(
                fontFamily: AppFonts.mono, fontSize: 28, color: AppColors.warning, letterSpacing: 1.5)),
        if (flatLabel != null) ...[
          const SizedBox(height: 4),
          Text('Flat $flatLabel', style: const TextStyle(color: Color(0xCCFFFFFF))),
        ],
      ]),
    );
  }
}

class _MeetingCard extends StatelessWidget {
  const _MeetingCard({required this.m, required this.onTap});
  final NextMeeting m;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final when = DateFormat('EEE d MMM · h:mm a').format(m.scheduledAt);
    return NavCard(
      icon: Icons.event_outlined,
      title: m.title,
      subtitle: [when, if (m.venue != null && m.venue!.isNotEmpty) m.venue!, m.rsvpLabel].join(' · '),
      onTap: onTap,
    );
  }
}
