import 'package:apartment_ledger/core/paging.dart';
import 'package:flutter_test/flutter_test.dart';

PageOf<int> _page(int page, int total) => PageOf(items: const [], page: page, size: 50, total: total);

void main() {
  test('the range says which rows are on the page', () {
    expect(_page(0, 160000).range, '1 to 50 of 1,60,000');
    expect(_page(2, 120).range, '101 to 120 of 120');
  });

  test('an exact fit has no empty last page', () {
    expect(_page(0, 50).hasNext, isFalse);
    expect(_page(0, 51).hasNext, isTrue);
    expect(_page(1, 100).hasNext, isFalse);
    expect(_page(1, 100).hasPrevious, isTrue);
    expect(PageOf.single(const <int>[]).hasNext, isFalse);
  });
}
