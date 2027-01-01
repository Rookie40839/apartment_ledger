import 'dart:async';

/// Runs the last of several quick calls, so that typing a word asks the server once.
class Debouncer {
  Timer? _timer;

  void call(void Function() action) {
    _timer?.cancel();
    _timer = Timer(const Duration(milliseconds: 350), action);
  }

  void dispose() => _timer?.cancel();
}
