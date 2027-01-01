import 'package:intl/intl.dart';

import 'json.dart';

/// One page of a long list. Pages start at 0.
class PageOf<T> {
  const PageOf({required this.items, required this.page, required this.size, required this.total});

  /// A list that fits on one page.
  PageOf.single(this.items)
      : page = 0,
        size = items.length,
        total = items.length;

  factory PageOf.fromJson(Map<String, dynamic> j, T Function(Map<String, dynamic>) parse) => PageOf(
        items: [for (final item in j['items'] as List<dynamic>? ?? const []) parse(item as Map<String, dynamic>)],
        page: jsonInt(j, 'page'),
        size: jsonInt(j, 'size'),
        total: jsonInt(j, 'total'),
      );

  final List<T> items;
  final int page;
  final int size;
  final int total;

  bool get hasPrevious => page > 0;
  bool get hasNext => (page + 1) * size < total;

  /// "51 to 100 of 60,000".
  String get range {
    final n = NumberFormat.decimalPattern('en_IN');
    final last = (page + 1) * size;
    return '${n.format(page * size + 1)} to ${n.format(last < total ? last : total)} of ${n.format(total)}';
  }
}
