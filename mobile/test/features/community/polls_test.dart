import 'package:apartment_ledger/features/community/community_repository.dart';
import 'package:apartment_ledger/features/community/polls_tab.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('checkPollInput needs a question and two different options', () {
    expect(checkPollInput(['', 'A', 'B', '', '', '']).error, isNotNull);
    expect(checkPollInput(['Q', 'A', '', '', '', '']).error, contains('two options'));
    expect(checkPollInput(['Q', 'A', ' a ', '', '', '']).error, contains('different'));
    expect(checkPollInput(['Q', 'A', 'B', '', '', '0']).error, contains('1 to 90'));
    expect(checkPollInput(['Q', 'A', 'B', '', '', 'x']).error, contains('1 to 90'));
    final ok = checkPollInput([' Q ', 'A', 'B', 'C', '', '7']);
    expect(ok.error, isNull);
    expect(ok.title, 'Q');
    expect(ok.options, ['A', 'B', 'C']);
    expect(ok.days, 7);
    expect(checkPollInput(['Q', 'A', 'B', '', '', '']).days, isNull);
  });

  test('percentLabel handles an empty poll', () {
    expect(percentLabel(0, 0), '0%');
    expect(percentLabel(1, 3), '33%');
    expect(percentLabel(2, 2), '100%');
  });

  test('Poll hides results until the server sends counts', () {
    final hidden = Poll.fromJson({
      'id': 'p1',
      'title': 'Colour',
      'open': true,
      'hasVoted': false,
      'options': [
        {'id': 'o1', 'text': 'Blue'},
      ],
    });
    expect(hidden.showResults, isFalse);
    expect(hidden.options.first.votes, isNull);

    final shown = Poll.fromJson({
      'id': 'p1',
      'title': 'Colour',
      'open': false,
      'hasVoted': true,
      'totalVotes': 3,
      'options': [
        {'id': 'o1', 'text': 'Blue', 'votes': 3},
      ],
    });
    expect(shown.showResults, isTrue);
    expect(shown.options.first.votes, 3);
  });
}
