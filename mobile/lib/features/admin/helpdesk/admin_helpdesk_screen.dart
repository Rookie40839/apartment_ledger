import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';

import '../../../shared/async_body.dart';
import '../../helpdesk/complaints_screen.dart' show ComplaintStatusChip, shortDate;
import '../../helpdesk/helpdesk_repository.dart';
import 'admin_complaint_screen.dart';
import 'admin_helpdesk_repository.dart';

const _filters = [('ACTIVE', 'Active'), ('RESOLVED', 'Resolved'), ('CLOSED', 'Closed'), ('ALL', 'All')];

bool matchesFilter(Complaint c, String filter) => switch (filter) {
      'ACTIVE' => c.status == 'OPEN' || c.status == 'IN_PROGRESS',
      'RESOLVED' => c.status == 'RESOLVED',
      'CLOSED' => c.status == 'CLOSED',
      _ => true,
    };

class AdminHelpdeskScreen extends ConsumerStatefulWidget {
  const AdminHelpdeskScreen({super.key});
  @override
  ConsumerState<AdminHelpdeskScreen> createState() => _AdminHelpdeskScreenState();
}

class _AdminHelpdeskScreenState extends ConsumerState<AdminHelpdeskScreen> {
  String _filter = 'ACTIVE';

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Helpdesk')),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 12, 16, 8),
          child: Wrap(spacing: 8, children: [
            for (final (value, label) in _filters)
              ChoiceChip(label: Text(label), selected: _filter == value, onSelected: (_) => setState(() => _filter = value)),
          ]),
        ),
        Expanded(
          child: AsyncBody<List<Complaint>>(
            value: ref.watch(adminComplaintsProvider),
            onRetry: () => ref.invalidate(adminComplaintsProvider),
            data: (all) {
              final list = [for (final c in all) if (matchesFilter(c, _filter)) c];
              return RefreshIndicator(
                onRefresh: () async {
                  ref.invalidate(adminComplaintsProvider);
                  await ref.read(adminComplaintsProvider.future);
                },
                child: list.isEmpty
                    ? ListView(children: const [SizedBox(height: 100), Center(child: Text('No complaints here.'))])
                    : ListView.builder(
                        physics: const AlwaysScrollableScrollPhysics(),
                        padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                        itemCount: list.length,
                        itemBuilder: (_, i) {
                          final c = list[i];
                          return Card(
                            child: ListTile(
                              title: Text(c.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                              subtitle: Text('${c.aptCode ?? 'Flat'} · ${c.ticketId ?? ''} · ${shortDate(c.createdAt)}'),
                              trailing: ComplaintStatusChip(c.status),
                              onTap: () => Navigator.of(context).push(
                                  MaterialPageRoute<void>(builder: (_) => AdminComplaintScreen(complaintId: c.id))),
                            ),
                          );
                        },
                      ),
              );
            },
          ),
        ),
      ]),
    );
  }
}
