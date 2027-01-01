import 'package:google_mlkit_pose_detection/google_mlkit_pose_detection.dart';
import 'dart:math';

class SquatsDetector {
  final int targetReps;
  final Function(int) onRepComplete;
  final Function() onExerciseComplete;
  int _currentReps = 0;
  bool _ready = false;
  bool _down = false;
  int _stable = 0;
  double? _standingY;
  double? _standingShoulderY;
  String status = 'Stand upright, full body visible';
  SquatsDetector({required this.targetReps, required this.onRepComplete,
    required this.onExerciseComplete});

  void processPose(Pose pose) {
    if (_currentReps >= targetReps) return;
    final angles = <double>[];
    final hips = <double>[];
    final shoulders = <double>[];
    final lengths = <double>[];
    for (final side in [
      [PoseLandmarkType.leftShoulder, PoseLandmarkType.leftHip, PoseLandmarkType.leftKnee, PoseLandmarkType.leftAnkle],
      [PoseLandmarkType.rightShoulder, PoseLandmarkType.rightHip, PoseLandmarkType.rightKnee, PoseLandmarkType.rightAnkle],
    ]) {
      final s = pose.landmarks[side[0]];
      final h = pose.landmarks[side[1]];
      final k = pose.landmarks[side[2]];
      final a = pose.landmarks[side[3]];
      if (s == null || h == null || k == null || a == null ||
          [s,h,k,a].any((p) => p.likelihood < 0.5)) continue;
      final ux = h.x-k.x, uy = h.y-k.y;
      final vx = a.x-k.x, vy = a.y-k.y;
      final norm = sqrt((ux*ux+uy*uy)*(vx*vx+vy*vy));
      final torso = sqrt(pow(s.x-h.x,2)+pow(s.y-h.y,2));
      if (norm < 1 || torso < 5) continue;
      angles.add(acos(((ux*vx+uy*vy)/norm).clamp(-1.0,1.0))*180/pi);
      hips.add(h.y);
      shoulders.add(s.y);
      lengths.add(torso);
    }
    if (angles.isEmpty) {
      status = 'Show hips, knees and ankles';
      _stable = 0;
      return;
    }
    final angle = angles.reduce((a,b)=>a+b)/angles.length;
    final y = hips.reduce((a,b)=>a+b)/hips.length;
    final shoulderY = shoulders.reduce((a,b)=>a+b)/shoulders.length;
    final scale = lengths.reduce((a,b)=>a+b)/lengths.length;
    final drop = _standingY == null ? 0.0 : (y-_standingY!)/scale;
    final shoulderDrop = _standingShoulderY == null ? 0.0 : (shoulderY-_standingShoulderY!)/scale;
    final downVotes = (angle <= 130 ? 1 : 0) + (drop >= 0.30 ? 1 : 0) + (shoulderDrop >= 0.30 ? 1 : 0);
    final upVotes = (angle >= 155 ? 1 : 0) + (drop.abs() <= 0.18 ? 1 : 0) + (shoulderDrop.abs() <= 0.18 ? 1 : 0);
    status = 'Knee: ${angle.round()}° | Hip: ${drop.toStringAsFixed(2)} | Shoulder: ${shoulderDrop.toStringAsFixed(2)} | ${!_ready ? "Stand" : _down ? "Rise" : "Squat"}';
    final condition = !_ready ? angle >= 155 : !_down
      ? (downVotes >= 2 && angle <= 150)
      : (upVotes >= 2 && angle >= 145);
    if (!condition) { _stable = 0; return; }
    if (++_stable < 2) return;
    _stable = 0;
    if (!_ready) { _ready = true; _standingY = y; _standingShoulderY = shoulderY; return; }
    if (!_down) { _down = true; return; }
    _down = false;
    _standingY = y;
    _standingShoulderY = shoulderY;
    onRepComplete(++_currentReps);
    if (_currentReps >= targetReps) onExerciseComplete();
  }

  void reset() {
    _currentReps = 0; _ready = false; _down = false;
    _stable = 0; _standingY = null; _standingShoulderY = null;
  }
}
