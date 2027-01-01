import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

/// The native side stores a salted PIN verifier and applies retry limits.
class ParentPin {
  static const _channel = MethodChannel('com.example.push2unlock/parental_pin');

  static Future<bool> hasPin() async =>
      await _channel.invokeMethod<bool>('hasPin') ?? false;

  static Future<bool> ensureConfigured(BuildContext context) async {
    try {
      if (await hasPin()) return true;
      if (!context.mounted) return false;
      return _show(context, _PinMode.create, 'configure');
    } on PlatformException {
      return false;
    }
  }

  static Future<bool> authorize(BuildContext context, String purpose) async {
    try {
      final exists = await hasPin();
      if (!context.mounted) return false;
      return _show(context, exists ? _PinMode.verify : _PinMode.create, purpose);
    } on PlatformException {
      return false;
    }
  }

  static Future<bool> change(BuildContext context) async {
    try {
      final exists = await hasPin();
      if (!context.mounted) return false;
      return _show(context, exists ? _PinMode.change : _PinMode.create, 'change');
    } on PlatformException {
      return false;
    }
  }

  static Future<bool> _show(BuildContext context, _PinMode mode, String purpose) async =>
      await showDialog<bool>(
        context: context,
        barrierDismissible: false,
        builder: (_) => _PinDialog(mode: mode, purpose: purpose),
      ) ?? false;
}

enum _PinMode { create, verify, change }

class _PinDialog extends StatefulWidget {
  final _PinMode mode;
  final String purpose;
  const _PinDialog({required this.mode, required this.purpose});

  @override
  State<_PinDialog> createState() => _PinDialogState();
}

class _PinDialogState extends State<_PinDialog> {
  final _old = TextEditingController();
  final _pin = TextEditingController();
  final _confirm = TextEditingController();
  bool _busy = false;
  String? _error;
  bool get _creating => widget.mode == _PinMode.create;
  bool get _changing => widget.mode == _PinMode.change;
  bool get _verifying => widget.mode == _PinMode.verify;

  @override
  void dispose() {
    _old.clear();
    _pin.clear();
    _confirm.clear();
    _old.dispose();
    _pin.dispose();
    _confirm.dispose();
    super.dispose();
  }

  bool _valid(String value) => RegExp(r'^[0-9]{6}$').hasMatch(value);

  Future<void> _submit() async {
    if (_busy) return;
    if (!_valid(_pin.text) || (_changing && !_valid(_old.text))) {
      setState(() => _error = 'Enter exactly six digits.');
      return;
    }
    if (!_verifying && _pin.text != _confirm.text) {
      setState(() => _error = 'The two PINs do not match.');
      return;
    }
    setState(() { _busy = true; _error = null; });
    try {
      final method = _creating ? 'createPin' : _changing ? 'changePin' : 'verifyPin';
      final response = await ParentPin._channel.invokeMapMethod<String, dynamic>(method, {
        'pin': _pin.text,
        'oldPin': _changing ? _old.text : null,
        'purpose': widget.purpose,
      });
      if (!mounted) return;
      if (response?['ok'] == true) {
        Navigator.of(context).pop(true);
        return;
      }
      final retry = (response?['retryAfter'] as num?)?.toInt() ?? 0;
      final reason = response?['reason'];
      if (_verifying) _pin.clear();
      if (_changing) _old.clear();
      setState(() {
        _error = retry > 0
            ? 'Too many attempts. Try again in $retry seconds.'
            : reason == 'wrong_pin' ? 'Incorrect parent PIN.'
            : reason == 'already_set' ? 'A parent PIN is already configured.'
            : 'Could not verify or save the PIN.';
      });
    } catch (_) {
      if (mounted) setState(() => _error = 'PIN operation failed. Try again.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Widget _field(TextEditingController controller, String label, {bool focus = false, bool submit = false}) {
    return Padding(
      padding: const EdgeInsets.only(top: 12),
      child: TextField(
        controller: controller,
        autofocus: focus,
        obscureText: true,
        keyboardType: TextInputType.number,
        textInputAction: submit ? TextInputAction.done : TextInputAction.next,
        inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(6)],
        autocorrect: false,
        enableSuggestions: false,
        enableInteractiveSelection: false,
        enabled: !_busy,
        decoration: InputDecoration(labelText: label, border: const OutlineInputBorder()),
        onSubmitted: submit ? (_) => _submit() : null,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final title = _creating ? 'Set parent PIN' : _changing ? 'Change parent PIN' : 'Parent PIN required';
    return AlertDialog(
      title: Text(title),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(_creating
                ? 'Choose a six-digit PIN known only to the parent. It protects settings and pausing. Keep it somewhere safe.'
                : _changing ? 'Enter your current PIN and choose a new six-digit PIN.'
                : widget.purpose == 'pause'
                    ? 'Enter the parent PIN to pause app protection.'
                    : widget.purpose == 'device_protection'
                        ? 'Enter the parent PIN to change Android device protection.'
                        : 'Enter the parent PIN to open protected settings.'),
            if (_changing) _field(_old, 'Current PIN', focus: true),
            _field(_pin, _verifying ? 'Parent PIN' : 'New PIN',
                focus: !_changing, submit: _verifying),
            if (!_verifying) _field(_confirm, 'Confirm PIN', submit: true),
            if (_error != null) Padding(
              padding: const EdgeInsets.only(top: 12),
              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
            ),
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: _busy ? null : () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _busy ? null : _submit, child: Text(_busy ? 'Please wait...' : _verifying ? 'Unlock' : 'Save PIN')),
      ],
    );
  }
}
