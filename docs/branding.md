# WiFi Euy app logo (v0.12.1-alpha)

User-supplied artwork (blue phone, red disconnected Wi-Fi indicator, green USB adapter signal). The supplied design is unchanged; the 1536×1536 source was resized to 192×192, only the exterior black corner background was made transparent, and encoded as WebP for Android. The same verified image blob is used in the xxxhdpi launcher mipmap and density-independent in-app header drawable.

- Manifest icon and roundIcon both point to the actual launcher resource. Launcher-specific masking is controlled by the device; this is a legacy bitmap icon, not an invented or redrawn adaptive logo.
- MainActivity displays a 64dp logo beside the existing name and current BuildConfig version. The existing diagnostics, radio allowlist and controls are unchanged.
- Version code 15 / versionName 0.12.1-alpha. Packaging check requires both WebP assets in the APK.
- The icon is not evidence of internet support. MT7601U radio calibration and physical testing are still pending.

Asset git blob: a98107476b7f6e179e9a59fabd1d240b7c80b78d
