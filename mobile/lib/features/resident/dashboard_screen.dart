import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../core/theme.dart';
import '../../shared/ad_strip.dart';
import '../../shared/async_body.dart';
import '../../shared/eyebrow_label.dart';
import '../../shared/hero_card.dart';
import '../../shared/page_header.dart';
import '../../shared/quick_actions.dart';
import '../../core/file_download.dart';
import '../../shared/amount_text.dart';
import '../../shared/motion.dart';
import '../account/profile_repository.dart';
import '../community/community_repository.dart';
import '../community/community_screen.dart' show runWithToast;
import '../community/meeting_widgets.dart';
import '../helpdesk/helpdesk_repository.dart';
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
    // Extra detail for the cards; Home shows the dashboard's own numbers if these fail.
    final notices = ref.watch(noticesProvider).valueOrNull ?? const <Notice>[];
    final complaints = ref.watch(complaintsProvider).valueOrNull;
    final recent = [
      for (final p in payments)
        if (p.status == 'CONFIRMED') p
    ].take(4).toList();
    return Scaffold(
      body: AsyncBody<ResidentDashboard>(
        value: value,
        onRetry: () => ref.invalidate(residentDashboardProvider),
        data: (d) => RefreshIndicator(
          onRefresh: () {
            ref.invalidate(unreadCountProvider);
            ref.invalidate(billsProvider);
            ref.invalidate(paymentsProvider);
            ref.invalidate(noticesProvider);
            ref.invalidate(complaintsProvider);
            return ref.refresh(residentDashboardProvider.future);
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
            children: staggered([
              const AdStrip(placement: AdPlacement.top, screen: 'HOME'),
              const SizedBox(height: 8),
              PageHeader(
                barTitle: 'Home',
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
                      icon: s.isWaiting ? LucideIcons.hourglass : LucideIcons.circleAlert,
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
              const SizedBox(height: 14),
              QuickActions([
                QuickAction(LucideIcons.creditCard, 'Pay dues', () => context.go('/resident/dues')),
                QuickAction(LucideIcons.pencil, 'Raise complaint', () => context.go('/resident/helpdesk/new'),
                    tone: QuickTone.amber),
                QuickAction(LucideIcons.fileText, 'Documents', () => context.go('/resident/documents'),
                    tone: QuickTone.blue),
                QuickAction(LucideIcons.messageCircle, 'Community', () => context.go('/resident/community'),
                    tone: QuickTone.ink),
              ]),
              if (d.nextMeeting != null) ...[
                const SizedBox(height: 14),
                _MeetingCard(m: d.nextMeeting!),
              ],
              const SizedBox(height: 18),
              SectionHeader('Latest notices', action: 'View all', onAction: () => context.go('/resident/community')),
              if (d.latestNotices.isEmpty)
                const Padding(
                  padding: EdgeInsets.symmetric(vertical: 8),
                  child: Text('No notices right now.', style: TextStyle(color: AppColors.textMuted)),
                )
              else
                _NoticeCarousel(notices: d.latestNotices, details: notices),
              const SizedBox(height: 14),
              _ComplaintsCard(count: d.pendingComplaints, complaints: complaints),
              if (recent.isNotEmpty) ...[
                const SizedBox(height: 18),
                SectionHeader('Recent payments', action: 'Ledger', onAction: () => context.go('/resident/ledger')),
                _RecentPayments(payments: recent),
              ],
              const SizedBox(height: 12),
              const AdStrip(placement: AdPlacement.bottom, screen: 'HOME'),
            ]),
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
      clipBehavior: Clip.antiAlias,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppRadii.card + 2),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [Color(0xFF1E4A3B), Color(0xFF0F3127)],
        ),
        boxShadow: const [BoxShadow(color: Color(0x3314382C), blurRadius: 16, offset: Offset(0, 6))],
      ),
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: () {
            Clipboard.setData(ClipboardData(text: aptCode));
            ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Apartment code copied.')));
          },
          child: Padding(
            padding: const EdgeInsets.fromLTRB(20, 18, 20, 18),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              const EyebrowLabel('Your apartment code', color: Color(0xB3FFFFFF)),
              const SizedBox(height: 14),
              Text(aptCode,
                  style: const TextStyle(
                      fontFamily: AppFonts.mono,
                      fontSize: 30,
                      color: AppColors.warning,
                      letterSpacing: 1.2,
                      height: 1)),
              if (flatLabel != null) ...[
                const SizedBox(height: 10),
                Text('Flat $flatLabel', style: const TextStyle(color: Color(0xCCFFFFFF), fontSize: 13)),
              ],
              const SizedBox(height: 14),
              const Text('Tap to copy your code', style: TextStyle(color: Color(0x99FFFFFF), fontSize: 12)),
            ]),
          ),
        ),
      ),
    );
  }
}

/// RES-01 "Next meeting": venue in the eyebrow, title and time, then a live countdown and
/// RSVP chips that answer from Home.
class _MeetingCard extends ConsumerStatefulWidget {
  const _MeetingCard({required this.m});
  final NextMeeting m;

  @override
  ConsumerState<_MeetingCard> createState() => _MeetingCardState();
}

class _MeetingCardState extends ConsumerState<_MeetingCard> {
  bool _busy = false;
  String? _answer;

  Future<void> _rsvp(String answer) async {
    setState(() => _busy = true);
    final ok = await runWithToast(context, () => ref.read(communityRepositoryProvider).rsvp(widget.m.id, answer));
    if (!mounted) return;
    setState(() {
      _busy = false;
      if (ok) _answer = answer;
    });
    if (ok) ref.invalidate(residentDashboardProvider);
  }

  @override
  Widget build(BuildContext context) {
    final m = widget.m;
    final mine = _answer ?? m.myRsvp;
    return AppCard(
      onTap: () => context.go('/resident/community?tab=meetings'),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Container(
            width: 40,
            height: 40,
            decoration: BoxDecoration(color: const Color(0xFFE6EEFA), borderRadius: BorderRadius.circular(10)),
            child: const Icon(LucideIcons.calendar, size: 19, color: Color(0xFF2F5D9A)),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(['Next meeting', if (m.venue != null && m.venue!.isNotEmpty) m.venue!].join(' · ').toUpperCase(),
                  style: kMonoLabel.copyWith(color: AppColors.forest, fontSize: 10.5)),
              const SizedBox(height: 4),
              Text(m.title, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: AppColors.text)),
              const SizedBox(height: 2),
              Text(DateFormat('EEE d MMM · h:mm a').format(m.scheduledAt),
                  style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
            ]),
          ),
        ]),
        const Padding(padding: EdgeInsets.symmetric(vertical: 12), child: Divider()),
        Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
          Expanded(
            flex: 2,
            child: Countdown(
              at: m.scheduledAt,
              builder: (_, t) => Text.rich(
                TextSpan(
                  style: const TextStyle(fontSize: 12.5, color: AppColors.textMuted),
                  children: [
                    const TextSpan(text: 'Starts in '),
                    TextSpan(text: t, style: const TextStyle(fontWeight: FontWeight.w700, color: AppColors.text)),
                  ],
                ),
              ),
            ),
          ),
          Expanded(
            flex: 3,
            child: Wrap(spacing: 6, runSpacing: 6, alignment: WrapAlignment.end, children: [
              for (final (value, label) in const [
                ('ATTENDING', 'Attending'),
                ('MAYBE', 'Maybe'),
                ('NOT_ATTENDING', 'Not going'),
              ])
                _RsvpChip(label: label, selected: mine == value, onTap: _busy ? null : () => _rsvp(value)),
            ]),
          ),
        ]),
      ]),
    );
  }
}

class _RsvpChip extends StatelessWidget {
  const _RsvpChip({required this.label, required this.selected, this.onTap});
  final String label;
  final bool selected;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => Semantics(
        button: true,
        selected: selected,
        child: PressScale(
          child: GestureDetector(
            onTap: onTap,
            child: AnimatedContainer(
              duration: Motion.fast,
              padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 6),
              decoration: BoxDecoration(
                color: selected ? AppColors.actionSoft : AppColors.surface,
                borderRadius: BorderRadius.circular(AppRadii.pill),
                border: Border.all(color: selected ? AppColors.action : AppColors.border),
              ),
              child: Text(label,
                  style: TextStyle(
                      fontSize: 12, fontWeight: FontWeight.w600, color: selected ? AppColors.forest : AppColors.text)),
            ),
          ),
        ),
      );
}

/// RES-01 "Latest notices": a sideways row of notice cards; the one in the middle stands
/// straight and the others lean back a little as they slide.
class _NoticeCarousel extends StatefulWidget {
  const _NoticeCarousel({required this.notices, required this.details});
  final List<NoticeSummary> notices;
  final List<Notice> details;

  @override
  State<_NoticeCarousel> createState() => _NoticeCarouselState();
}

class _NoticeCarouselState extends State<_NoticeCarousel> {
  final _page = PageController(viewportFraction: 0.62);

  @override
  void dispose() {
    _page.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final byId = {for (final n in widget.details) n.id: n};
    return SizedBox(
      height: 232,
      child: PageView.builder(
        controller: _page,
        padEnds: false,
        itemCount: widget.notices.length,
        itemBuilder: (context, i) => AnimatedBuilder(
          animation: _page,
          builder: (context, child) {
            final page = _page.hasClients && _page.position.haveDimensions ? _page.page ?? 0 : 0.0;
            final delta = (i - page).clamp(-1.0, 1.0);
            return Transform(
              alignment: delta > 0 ? Alignment.centerLeft : Alignment.centerRight,
              transform: Matrix4.identity()
                ..setEntry(3, 2, 0.0012)
                ..rotateY(-0.28 * delta),
              child: Opacity(opacity: 1 - 0.25 * delta.abs(), child: child),
            );
          },
          child: Padding(
            padding: const EdgeInsets.fromLTRB(2, 4, 12, 12),
            child: _NoticeCard(summary: widget.notices[i], detail: byId[widget.notices[i].id], fresh: i == 0),
          ),
        ),
      ),
    );
  }
}

class _NoticeCard extends StatelessWidget {
  const _NoticeCard({required this.summary, this.detail, this.fresh = false});
  final NoticeSummary summary;
  final Notice? detail;
  final bool fresh;

  @override
  Widget build(BuildContext context) {
    final when = DateFormat('d MMM').format(summary.createdAt);
    return AppCard(
      padding: const EdgeInsets.all(14),
      onTap: () => context.go('/resident/community'),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          StatusPill(summary.urgent ? 'Urgent' : 'Notice', tone: summary.urgent ? PillTone.red : PillTone.grey),
          const Spacer(),
          if (fresh) const StatusPill('New', tone: PillTone.ink, dot: false),
        ]),
        const SizedBox(height: 10),
        Text(summary.title,
            maxLines: 3,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 14.5, fontWeight: FontWeight.w700, color: AppColors.text, height: 1.3)),
        const SizedBox(height: 6),
        Text(when, style: const TextStyle(fontSize: 11.5, color: AppColors.textMuted)),
        if (detail != null && detail!.body.isNotEmpty) ...[
          const SizedBox(height: 8),
          Expanded(
            child: Text(detail!.body,
                overflow: TextOverflow.fade,
                style: const TextStyle(fontSize: 12, color: AppColors.textMuted, height: 1.45)),
          ),
        ],
      ]),
    );
  }
}

/// "Open complaints 2 · 1 open · 1 in progress" with a View button.
class _ComplaintsCard extends StatelessWidget {
  const _ComplaintsCard({required this.count, this.complaints});
  final int count;
  final List<Complaint>? complaints;

  @override
  Widget build(BuildContext context) {
    final open = complaints?.where((c) => c.status == 'OPEN').length;
    final working = complaints?.where((c) => c.status == 'IN_PROGRESS').length;
    return AppCard(
      onTap: () => context.go('/resident/helpdesk'),
      child: Row(children: [
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Text('Open complaints', style: TextStyle(fontSize: 12.5, color: AppColors.textMuted)),
            const SizedBox(height: 4),
            CountUpText(count,
                style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w700, color: AppColors.text)),
            if (open != null && working != null) ...[
              const SizedBox(height: 2),
              Text('$open open · $working in progress',
                  style: const TextStyle(fontSize: 12, color: AppColors.textMuted)),
            ],
          ]),
        ),
        OutlinedButton(
          onPressed: () => context.go('/resident/helpdesk'),
          style: OutlinedButton.styleFrom(
              minimumSize: const Size(0, 38), padding: const EdgeInsets.symmetric(horizontal: 16)),
          child: const Text('View'),
        ),
      ]),
    );
  }
}

/// RES-01 "Recent payments": confirmed payments with a Paid pill and a receipt download.
class _RecentPayments extends ConsumerWidget {
  const _RecentPayments({required this.payments});
  final List<Payment> payments;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return AppCard(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 4),
      child: Column(children: [
        for (final (i, p) in payments.indexed) ...[
          if (i > 0) const Divider(),
          Padding(
            padding: const EdgeInsets.symmetric(vertical: 10),
            child: Row(children: [
              Container(
                width: 38,
                height: 38,
                decoration: BoxDecoration(color: AppColors.actionSoft, borderRadius: BorderRadius.circular(10)),
                child: const Icon(LucideIcons.receiptText, size: 18, color: AppColors.forest),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  AmountText(p.amountPaise, fontSize: 15, color: AppColors.text, animate: false),
                  Text(
                    [
                      if (DateTime.tryParse(p.paymentDate ?? '') case final d?) DateFormat('d MMM yyyy').format(d),
                      if (p.paymentMethod != null) methodLabel(p.paymentMethod!),
                    ].join(' · '),
                    style: const TextStyle(fontSize: 12, color: AppColors.textMuted),
                  ),
                ]),
              ),
              const StatusPill('Paid', tone: PillTone.green),
              IconButton(
                tooltip: 'Download receipt',
                icon: const Icon(LucideIcons.download, size: 18, color: AppColors.text),
                onPressed: () => runWithToast(context, () async {
                  final bytes = await ref.read(duesRepositoryProvider).receipt(p.id);
                  await saveAndOpenPdf(bytes, 'receipt-${p.id}.pdf');
                }),
              ),
            ]),
          ),
        ],
      ]),
    );
  }
}

/// "UPI", "Cheque", "Bank transfer" for a payment method code.
String methodLabel(String code) => switch (code) {
      'UPI' => 'UPI',
      'CASH' => 'Cash',
      'CHEQUE' => 'Cheque',
      'CARD' => 'Card',
      'NEFT' || 'IMPS' || 'RTGS' => code,
      'BANK_TRANSFER' => 'Bank transfer',
      _ => code.isEmpty ? '' : code[0] + code.substring(1).toLowerCase().replaceAll('_', ' '),
    };
