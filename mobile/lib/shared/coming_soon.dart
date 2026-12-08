import 'package:material_ui/material_ui.dart';

/// Stand-in for a tab whose screen has not been built yet.
class ComingSoon extends StatelessWidget {
  const ComingSoon(this.title, {super.key});
  final String title;

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(title)),
        body: const Center(child: Text('Coming soon')),
      );
}
