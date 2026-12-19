import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/api_error.dart';
import '../../../core/money.dart';
import '../../../shared/page_header.dart';
import 'bill_detail_screen.dart' show ErrorBanner;
import 'dues_repository.dart';
import 'dues_screen.dart' show monthLabel;
import 'pay_to_society_card.dart';
import 'submit_payment_screen.dart';
import 'utr_payment.dart';
import '../../../shared/chrome.dart';

/// V2: tick the unpaid bills one transfer covers, pay the total, then enter its UTR once.
/// Pops with true once the server has it.
class PaySeveralScreen extends ConsumerStatefulWidget {
  const PaySeveralScreen({super.key, required this.bills});
  final List<BillToPay> bills;

  @override
  ConsumerState<PaySeveralScreen> createState() => _PaySeveralScreenState();
}

class _PaySeveralScreenState extends ConsumerState<PaySeveralScreen> {
  final _chosen = <String>{};

  List<BillToPay> get _selected => [for (final b in widget.bills) if (_chosen.contains(b.id)) b];

  Future<void> _submit() async {
    final navigator = Navigator.of(context);
    final sent = await navigator.push<bool>(
        MaterialPageRoute(builder: (_) => SubmitPaymentScreen(bills: _selected)));
    if (sent == true && mounted) navigator.pop(true);
  }

  @override
  Widget build(BuildContext context) {
    final selected = _selected;
    final total = selected.fold<int>(0, (sum, b) => sum + b.payablePaise);
    // The society's details are the same for every bill; only the amount and the link are per bill.
    final detailsOf = paymentDetailsProvider(widget.bills.first.id);
    return Scaffold(
      appBar: SubPageAppBar(),
      body: ListView(padding: const EdgeInsets.fromLTRB(16, 4, 16, 24), children: [
        const PageHeader(title: 'Pay several bills', subtitle: 'Tick the bills you are paying with one transfer.'),
        Card(
          child: Column(children: [
            for (final b in widget.bills)
              CheckboxListTile(
                value: _chosen.contains(b.id),
                title: Text(monthLabel(b.billingMonth)),
                secondary: Text(formatPaise(b.payablePaise)),
                controlAffinity: ListTileControlAffinity.leading,
                onChanged: !_chosen.contains(b.id) && _chosen.length >= maxBillsPerPayment
                    ? null
                    : (on) => setState(() => on == true ? _chosen.add(b.id) : _chosen.remove(b.id)),
              ),
          ]),
        ),
        if (selected.isNotEmpty) ...[
          const SizedBox(height: 12),
          ref.watch(detailsOf).when(
                skipLoadingOnRefresh: true,
                data: (d) => PayToSocietyCard(details: d.forTotal(total), waitingCount: 0, onSubmit: _submit),
                loading: () =>
                    const Center(child: Padding(padding: EdgeInsets.all(16), child: CircularProgressIndicator())),
                error: (e, _) => Column(children: [
                  ErrorBanner(e is ApiError ? e.message : 'Could not load the payment details.'),
                  OutlinedButton(onPressed: () => ref.invalidate(detailsOf), child: const Text('Try again')),
                ]),
              ),
        ],
      ]),
    );
  }
}
