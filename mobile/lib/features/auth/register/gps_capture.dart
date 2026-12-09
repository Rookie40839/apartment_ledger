import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:geolocator/geolocator.dart';
import 'package:material_ui/material_ui.dart';

import '../../../core/theme.dart';
import 'registration_repository.dart';
import 'registration_validation.dart';

/// Why a location could not be read.
enum GpsProblem { serviceOff, denied, deniedForever, failed }

class GpsUnavailable implements Exception {
  const GpsUnavailable(this.problem);
  final GpsProblem problem;
}

/// Maps the OS permission answer to a problem, or null when we may read the location.
GpsProblem? problemFor(LocationPermission p) => switch (p) {
      LocationPermission.whileInUse || LocationPermission.always => null,
      LocationPermission.deniedForever => GpsProblem.deniedForever,
      _ => GpsProblem.denied,
    };

/// Reads one GPS fix. Behind a provider so widget tests can swap it out.
abstract class LocationSource {
  /// Throws [GpsUnavailable] when there is no fix to be had.
  Future<GeoPoint> current();
  Future<void> openAppSettings();
  Future<void> openLocationSettings();
}

class GeolocatorSource implements LocationSource {
  @override
  Future<GeoPoint> current() async {
    if (!await Geolocator.isLocationServiceEnabled()) throw const GpsUnavailable(GpsProblem.serviceOff);
    var permission = await Geolocator.checkPermission();
    if (permission == LocationPermission.denied) permission = await Geolocator.requestPermission();
    final problem = problemFor(permission);
    if (problem != null) throw GpsUnavailable(problem);
    try {
      final p = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 25)),
      );
      return GeoPoint(p.latitude, p.longitude, accuracyM: p.accuracy);
    } on TimeoutException {
      throw const GpsUnavailable(GpsProblem.failed);
    } on LocationServiceDisabledException {
      throw const GpsUnavailable(GpsProblem.serviceOff);
    } on PermissionDeniedException {
      throw const GpsUnavailable(GpsProblem.denied);
    }
  }

  @override
  Future<void> openAppSettings() => Geolocator.openAppSettings();

  @override
  Future<void> openLocationSettings() => Geolocator.openLocationSettings();
}

final locationSourceProvider = Provider<LocationSource>((ref) => GeolocatorSource());

/// Captures a location for a registration form.
///
/// Shows why the location is needed before the OS prompt, explains a refusal, and for a
/// permanent refusal offers the app settings. With [allowManual] the user can type the
/// coordinates instead (the server accepts any coordinates for a society).
class GpsCapture extends ConsumerStatefulWidget {
  const GpsCapture({
    super.key,
    required this.rationale,
    required this.value,
    required this.onChanged,
    this.allowManual = false,
  });

  final String rationale;
  final GeoPoint? value;
  final ValueChanged<GeoPoint?> onChanged;
  final bool allowManual;

  @override
  ConsumerState<GpsCapture> createState() => _GpsCaptureState();
}

class _GpsCaptureState extends ConsumerState<GpsCapture> {
  bool _busy = false;
  GpsProblem? _problem;
  bool _manual = false;
  final _lat = TextEditingController();
  final _lng = TextEditingController();
  String? _manualError;

  @override
  void dispose() {
    _lat.dispose();
    _lng.dispose();
    super.dispose();
  }

  Future<void> _capture() async {
    if (_busy) return;
    setState(() {
      _busy = true;
      _problem = null;
    });
    try {
      final point = await ref.read(locationSourceProvider).current();
      if (mounted) widget.onChanged(point);
    } on GpsUnavailable catch (e) {
      if (mounted) setState(() => _problem = e.problem);
    } catch (_) {
      if (mounted) setState(() => _problem = GpsProblem.failed);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _useManual() {
    final error = validateLatitude(_lat.text) ?? validateLongitude(_lng.text);
    setState(() => _manualError = error);
    if (error != null) return;
    widget.onChanged(GeoPoint(double.parse(_lat.text.trim()), double.parse(_lng.text.trim())));
  }

  @override
  Widget build(BuildContext context) {
    final value = widget.value;
    if (value != null) return _captured(value);
    if (_manual) return _manualForm();
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Row(children: [
            const Icon(Icons.location_on_outlined, color: AppColors.primary),
            const SizedBox(width: 8),
            Expanded(child: Text('Location', style: Theme.of(context).textTheme.titleMedium)),
          ]),
          const SizedBox(height: 8),
          Text(widget.rationale),
          if (_problem != null) ...[
            const SizedBox(height: 12),
            Text(_problemText(_problem!), style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ],
          const SizedBox(height: 12),
          Wrap(spacing: 8, runSpacing: 8, children: [
            FilledButton.icon(
              onPressed: _busy ? null : _capture,
              icon: _busy
                  ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                  : const Icon(Icons.my_location),
              label: Text(_busy ? 'Finding you...' : (_problem == null ? 'Use my location' : 'Try again')),
            ),
            if (_problem == GpsProblem.deniedForever)
              OutlinedButton(
                onPressed: () => ref.read(locationSourceProvider).openAppSettings(),
                child: const Text('Open app settings'),
              ),
            if (_problem == GpsProblem.serviceOff)
              OutlinedButton(
                onPressed: () => ref.read(locationSourceProvider).openLocationSettings(),
                child: const Text('Turn on location'),
              ),
          ]),
          if (widget.allowManual)
            TextButton(
              onPressed: _busy ? null : () => setState(() => _manual = true),
              child: const Text('Enter coordinates instead'),
            ),
        ]),
      ),
    );
  }

  String _problemText(GpsProblem p) => switch (p) {
        GpsProblem.serviceOff => 'Location is turned off on this phone. Turn it on, then try again.',
        GpsProblem.denied => 'Location permission was not given. Tap Try again and choose Allow.',
        GpsProblem.deniedForever => 'Location is blocked for this app. Open app settings, allow location, '
            'then come back and try again.',
        GpsProblem.failed => 'We could not get a GPS fix. Move near a window or outdoors and try again.',
      };

  Widget _captured(GeoPoint p) {
    return Card(
      margin: EdgeInsets.zero,
      color: AppColors.accent.withValues(alpha: 0.08),
      child: ListTile(
        leading: const Icon(Icons.check_circle, color: AppColors.accent),
        title: Text(p.manual ? 'Coordinates entered' : 'Location captured'),
        subtitle: Text([
          '${p.lat.toStringAsFixed(5)}, ${p.lng.toStringAsFixed(5)}',
          if (p.accuracyM != null) 'accurate to about ${p.accuracyM!.round()} m',
        ].join(' · ')),
        trailing: TextButton(
          onPressed: () {
            setState(() => _manual = false);
            widget.onChanged(null);
          },
          child: const Text('Change'),
        ),
      ),
    );
  }

  Widget _manualForm() {
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Society coordinates', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 4),
          const Text('Find the building on a map app, long-press it and copy the two numbers. '
              'Residents are checked against this point, so use the society gate, not your home.'),
          const SizedBox(height: 12),
          Row(children: [
            Expanded(
              child: TextField(
                controller: _lat,
                keyboardType: const TextInputType.numberWithOptions(decimal: true, signed: true),
                decoration: const InputDecoration(labelText: 'Latitude', hintText: '12.9716'),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: TextField(
                controller: _lng,
                keyboardType: const TextInputType.numberWithOptions(decimal: true, signed: true),
                decoration: const InputDecoration(labelText: 'Longitude', hintText: '77.5946'),
              ),
            ),
          ]),
          if (_manualError != null) ...[
            const SizedBox(height: 8),
            Text(_manualError!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
          ],
          const SizedBox(height: 12),
          Wrap(spacing: 8, children: [
            FilledButton(onPressed: _useManual, child: const Text('Use these coordinates')),
            TextButton(
              onPressed: () => setState(() {
                _manual = false;
                _manualError = null;
              }),
              child: const Text('Use GPS instead'),
            ),
          ]),
        ]),
      ),
    );
  }
}
