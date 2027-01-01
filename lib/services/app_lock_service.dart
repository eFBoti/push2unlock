import 'package:shared_preferences/shared_preferences.dart';
import 'package:flutter/services.dart';

/// The native Android foreground service owns monitoring and the expiry check.
/// Flutter only synchronizes settings and presents the exercise UI.
class AppLockService {
  static const platform = MethodChannel('com.example.push2unlock/app_control');
  Function(String)? onAppBlocked;

  Future<Map<String, Object>> _settings() async {
    final prefs = await SharedPreferences.getInstance();
    return {
      'apps': prefs.getStringList('selectedApps') ?? ['Instagram', 'X'],
      'deadline': prefs.getInt('countdownEndTime') ?? 0,
    };
  }

  Future<bool> attach() async {
    platform.setMethodCallHandler((call) async {
      if (call.method == 'nativeAppBlocked' && call.arguments is String) {
        onAppBlocked?.call(call.arguments as String);
      }
    });
    try {
      await syncSettings();
      final enabled = await platform.invokeMethod<bool>('restoreNativeMonitoring') ?? false;
      final pending = await platform.invokeMethod<String>('takePendingBlockedApp');
      if (enabled && pending != null) onAppBlocked?.call(pending);
      return enabled;
    } catch (e) {
      print('[AppLockService] Restore failed: $e');
      return false;
    }
  }

  Future<void> syncSettings() async {
    try {
      await platform.invokeMethod('updateNativeConfig', await _settings());
    } catch (e) {
      print('[AppLockService] Settings sync failed: $e');
    }
  }

  Future<bool> isManagedLockEnabled() async {
    try {
      return await platform.invokeMethod<bool>('isManagedLockEnabled') ?? false;
    } catch (_) {
      return false;
    }
  }

  Future<bool> startMonitoring() async {
    if (!await isManagedLockEnabled() && !await checkOverlayPermission()) {
      await requestOverlayPermission();
      return false;
    }
    try {
      return await platform.invokeMethod<bool>('startNativeMonitoring', await _settings()) ?? false;
    } catch (e) {
      print('[AppLockService] Start failed: $e');
      return false;
    }
  }

  static Future<bool> checkOverlayPermission() async {
    try {
      return await platform.invokeMethod<bool>('checkOverlayPermission') ?? false;
    } catch (e) {
      print('[AppLockService] Overlay check failed: $e');
      return false;
    }
  }

  static Future<void> requestOverlayPermission() async {
    try {
      await platform.invokeMethod('requestOverlayPermission');
    } catch (e) {
      print('[AppLockService] Overlay request failed: $e');
    }
  }

  Future<void> stopMonitoring() async {
    await platform.invokeMethod('stopNativeMonitoring');
  }

  void dispose() {
    // The Android foreground service must survive activity recreation.
    platform.setMethodCallHandler(null);
  }
}
