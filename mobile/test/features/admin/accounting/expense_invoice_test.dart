import 'package:apartment_ledger/features/admin/accounting/accounting_repository.dart';
import 'package:apartment_ledger/features/admin/accounting/expense_forms.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('invoiceContentType accepts only what the server accepts', () {
    expect(invoiceContentType('bill.PDF'), 'application/pdf');
    expect(invoiceContentType('a.jpeg'), 'image/jpeg');
    expect(invoiceContentType('a.png'), 'image/png');
    expect(invoiceContentType('a.webp'), 'image/webp');
    expect(invoiceContentType('a.exe'), isNull);
    expect(invoiceContentType('noextension'), isNull);
  });

  test('Expense reads the invoice key and derives a file name', () {
    final e = Expense.fromJson({
      'id': 'e1',
      'categoryId': 'c1',
      'expenseDate': '2026-12-01',
      'amountPaise': 1000,
      'deleted': false,
      'invoiceS3Key': 'societies/s/expenses/u/bill.pdf',
    });
    expect(e.hasInvoice, isTrue);
    expect(e.invoiceName, 'bill.pdf');
    final none = Expense.fromJson({
      'id': 'e2',
      'categoryId': 'c1',
      'expenseDate': '2026-12-01',
      'amountPaise': 1000,
      'deleted': false,
    });
    expect(none.hasInvoice, isFalse);
  });
}
