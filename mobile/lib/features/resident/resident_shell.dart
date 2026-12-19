import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../shared/app_top_bar.dart';
import '../../shared/chrome.dart';

/// Bottom navigation for residents. Each tab keeps its own back stack.
class ResidentShell extends StatelessWidget {
  const ResidentShell({super.key, required this.shell, this.location = ''});
  final StatefulNavigationShell shell;
  final String location;

  @override
  Widget build(BuildContext context) {
    return _ShellChrome(
      builder: (chrome) => Scaffold(
        appBar: AppTopBar(home: '/resident', location: location),
        body: ChromeScope(controller: chrome, tabIndex: shell.currentIndex, location: location, child: shell),
        bottomNavigationBar: NavigationBar(
          selectedIndex: shell.currentIndex,
          // Tapping the current tab returns to its first screen.
          onDestinationSelected: (i) => shell.goBranch(i, initialLocation: i == shell.currentIndex),
          // DS3: the Canva tabs. Community and Documents open from tiles on Home.
          destinations: const [
            NavigationDestination(icon: Icon(LucideIcons.house), label: 'Home'),
            NavigationDestination(icon: Icon(LucideIcons.creditCard), label: 'Dues'),
            NavigationDestination(icon: Icon(LucideIcons.notebookText), label: 'Ledger'),
            NavigationDestination(icon: Icon(LucideIcons.pencil), label: 'Helpdesk'),
            NavigationDestination(icon: Icon(LucideIcons.bell), label: 'Alerts'),
          ],
        ),
      ),
    );
  }
}

/// Holds the shell's [ChromeController] (top bar title and scroll line).
class _ShellChrome extends StatefulWidget {
  const _ShellChrome({required this.builder});
  final Widget Function(ChromeController) builder;

  @override
  State<_ShellChrome> createState() => _ShellChromeState();
}

class _ShellChromeState extends State<_ShellChrome> {
  final _controller = ChromeController();

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Chrome(controller: _controller, child: widget.builder(_controller));
}
