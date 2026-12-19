import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

/// The text field under a form label. The redesign puts each label above its field
/// (FieldLabel) instead of inside it, so `widgetWithText(TextField, label)` no longer works.
/// Falls back to a field holding [label] as its own label or hint.
Finder fieldBelow(String label) => _FieldBelow(label);

class _FieldBelow extends Finder {
  _FieldBelow(this.label);
  final String label;

  @override
  String get description => 'text field below "$label"';

  @override
  Iterable<Element> apply(Iterable<Element> candidates) {
    final inside = find.widgetWithText(TextField, label).evaluate().toList();
    if (inside.isNotEmpty) return [inside.first];
    final labels = find.text(label, findRichText: true).evaluate().toList();
    if (labels.isEmpty) return const [];
    final labelBox = labels.first.renderObject as RenderBox?;
    if (labelBox == null || !labelBox.attached) return const [];
    final top = labelBox.localToGlobal(Offset.zero);
    final fields = find.byType(TextField).evaluate().where((e) {
      final box = e.renderObject as RenderBox?;
      if (box == null || !box.attached) return false;
      final p = box.localToGlobal(Offset.zero);
      return p.dy >= top.dy && (p.dx - top.dx).abs() < 40;
    }).toList()
      ..sort((a, b) => (a.renderObject as RenderBox)
          .localToGlobal(Offset.zero)
          .dy
          .compareTo((b.renderObject as RenderBox).localToGlobal(Offset.zero).dy));
    return fields.isEmpty ? const [] : [fields.first];
  }
}
