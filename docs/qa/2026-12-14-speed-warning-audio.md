# NAV-05 — speed-warning audio amplitude

Road-test complaint: beep too quiet. Exact PCM asset measured and rescaled without changing the existing tone, duration, envelope, playback stream, focus, user volume preference or global volume. Original blob b736bfef33fce76955cab86d14a8811e04632961; new blob 1499ad4fb49d285186c08ae07ee6c31c2486da3f.

```json
{
  "oldPeakDb": -7.131500730074421,
  "newPeakDb": -2.0005164576636596,
  "oldRmsDb": -14.98643090680639,
  "newRmsDb": -9.855447248753805,
  "gainDb": 5.130984272410762,
  "clipped": 0,
  "samples": 28886
}
```

Mono PCM 16-bit, 44.1 kHz, 0.655 seconds. Target sample peak -2 dBFS; no clipped samples. This is a digital amplitude measurement, not a physical loudness result. Physical Samsung/QS8 test at the same media volume, with music and navigation, remains mandatory. Preserve call-mode exclusion and user mute/volume control.
