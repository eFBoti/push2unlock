import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../services/parental_pin.dart';

class DeviceProtectionPage extends StatefulWidget {
  const DeviceProtectionPage({super.key});

  @override
  State<DeviceProtectionPage> createState() => _DeviceProtectionPageState();
}

class _DeviceProtectionPageState extends State<DeviceProtectionPage> {
  static const _channel = MethodChannel('com.example.push2unlock/device_protection');
  Map<String, dynamic> _status = {};
  bool _busy = false;
  String? _error;

  bool _flag(String key) => _status[key] == true;
  bool get _owner => _flag('deviceOwner');

  @override
  void initState() {
    super.initState();
    _refresh();
  }

  Future<void> _refresh() async {
    if (_busy) return;
    setState(() { _busy = true; _error = null; });
    try {
      final result = await _channel.invokeMapMethod<String, dynamic>('status');
      if (mounted) setState(() => _status = result ?? {});
    } catch (_) {
      if (mounted) setState(() => _error = 'Cannot read Android device protection status.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _change(String method) async {
    if (_busy) return;
    final enable = method == 'enable';
    final release = method == 'releaseTestOwner';
    final systemEnable = method == 'enableSystemLock';
    final systemDisable = method == 'disableSystemLock';
    setState(() { _busy = true; _error = null; });
    try {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(systemEnable ? 'Enable Android system app locking?' : systemDisable ? 'Disable system app locking?' : enable ? 'Enable device protection?' : release ? 'Release test Device Owner?' : 'Remove package protection?'),
          content: Text(systemEnable
              ? 'When monitoring is active and exercise time expires, Android suspends only the selected, supported apps. Their picture-in-picture and audio stop too. Open Push2Unlock to earn time. Pausing or disabling this mode resumes the apps suspended by Push2Unlock.'
              : systemDisable
                  ? 'This resumes the apps suspended by Push2Unlock and returns to the ordinary foreground lock screen.'
                  : enable
                      ? 'Android will protect only Push2Unlock from removal and app-control actions. If the camera permission is already granted, it will be fixed. No global settings will be restricted.'
                      : release
                          ? 'This resumes apps suspended by Push2Unlock, removes the package policies and attempts to release the Device Owner role using Android’s testing API. No data wipe or factory reset is performed. Android may refuse the release.'
                          : 'This resumes apps suspended by Push2Unlock and removes its additional per-app policies. The Device Owner role itself remains assigned until you release it.'),
          actions: [
            TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancel')),
            FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Continue')),
          ],
        ),
      );
      if (confirmed != true || !mounted) return;
      if (!await ParentPin.authorize(context, 'device_protection') || !mounted) return;
      final result = await _channel.invokeMapMethod<String, dynamic>(method);
      if (mounted) {
        setState(() => _status = result ?? {});
      }
    } catch (_) {
      if (mounted) setState(() => _error = 'Android did not complete the requested change. Refresh the status.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Widget _row(String title, bool enabled, {String? subtitle}) => ListTile(
    dense: true,
    leading: Icon(enabled ? Icons.check_circle : Icons.info_outline,
        color: enabled ? Colors.green : Colors.orange),
    title: Text(title),
    subtitle: subtitle == null ? null : Text(subtitle),
    trailing: Text(enabled ? 'Yes' : 'No'),
  );

  @override
  Widget build(BuildContext context) {
    final errors = <String>{
      ...((_status['errors'] as List?)?.whereType<String>() ?? const <String>[]),
      ...((_status['managedErrors'] as List?)?.whereType<String>() ?? const <String>[]),
    };
    final suspended = (_status['managedSuspended'] as List?)?.whereType<String>().toList() ?? [];
    final unresolved = (_status['managedUnresolved'] as List?)?.whereType<String>().toList() ?? [];
    return Scaffold(
      appBar: AppBar(
        title: const Text('Device protection'),
        actions: [IconButton(onPressed: _busy ? null : _refresh, icon: const Icon(Icons.refresh))],
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          if (_busy) const LinearProgressIndicator(),
          Card(child: Column(children: [
            _row('Device Owner assigned', _owner),
            _row('Uninstall block policy', _flag('uninstallBlocked')),
            _row('App-control policy (Force stop / Clear data)', _flag('userControlDisabled'),
              subtitle: _flag('supportsUserControl') ? 'Verify the actual Android app settings' : 'Requires Android 11 or later'),
            _row('Android system app locking enabled', _flag('managedLockEnabled')),
            _row('Unlock instruction configured', _flag('unlockMessageConfigured'),
                subtitle: 'System language: ${_status['unlockMessageLanguage'] ?? '—'}. Dialog display depends on the device manufacturer.'),
            _row('Camera permission fixed by policy', _flag('cameraFixed')),
            _row('Usage access currently granted', _flag('usageAccess')),
            _row('Display over other apps currently granted', _flag('overlayAccess')),
          ])),
          const SizedBox(height: 12),
          Text(_owner
              ? 'The Device Owner role is active. The additional policies affect only Push2Unlock. Special access settings are not automatically fixed by these policies.'
              : 'No Device Owner is assigned. This optional mode is intended for a separate, parent-managed test device. Provisioning is performed outside the app; ordinary PIN protection still works.'),
          if (_flag('managedLockEnabled')) ...[
            const SizedBox(height: 12),
            Text(suspended.isEmpty ? 'No selected apps currently suspended.' : 'Suspended by Push2Unlock: ${suspended.join(", ")}'),
            if (unresolved.isNotEmpty) Text('Not installed, unsupported or ambiguous: ${unresolved.join(", ")}'),
            const Text('Unlike the ordinary lock screen, this mode does not rely on usage access or display-over-apps permission.'),
          ],
          if (_error != null) Padding(padding: const EdgeInsets.only(top: 12),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error))),
          ...errors.map((error) => Padding(padding: const EdgeInsets.only(top: 8),
              child: Text(error, style: TextStyle(color: Theme.of(context).colorScheme.error)))),
          if (_owner) ...[
            const SizedBox(height: 20),
            FilledButton.icon(onPressed: _busy ? null : () => _change(
                _flag('managedLockEnabled') ? 'disableSystemLock' : 'enableSystemLock'),
                icon: const Icon(Icons.lock),
                label: Text(_flag('managedLockEnabled') ? 'Disable system app locking' : 'Enable system app locking')),
            OutlinedButton.icon(onPressed: _busy ? null : () => _change('enable'),
                icon: const Icon(Icons.verified_user), label: const Text('Enable / refresh device protection')),
            OutlinedButton(onPressed: _busy ? null : () => _change('disable'),
                child: const Text('Remove additional package policies')),
            TextButton(onPressed: _busy ? null : () => _change('releaseTestOwner'),
                child: const Text('Release test Device Owner')),
          ],
        ],
      ),
    );
  }
}
