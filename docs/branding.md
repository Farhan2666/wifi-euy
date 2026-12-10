# WiFi Euy app logo (v0.12.1-alpha)

User-supplied artwork (blue phone, red disconnected Wi-Fi indicator, green USB adapter signal). The supplied design is unchanged; the 1536×1536 source was resized to 192×192, only the exterior black corner background was made transparent, and encoded as WebP for Android. The same verified image blob is used in the xxxhdpi launcher mipmap and density-independent in-app header drawable.

- Manifest icon and roundIcon both point to the actual launcher resource. Launcher-specific masking is controlled by the device; this is a legacy bitmap icon, not an invented or redrawn adaptive logo.
- MainActivity displays a 64dp logo beside the existing name and current BuildConfig version. The existing diagnostics, radio allowlist and controls are unchanged.
- Version code 15 / versionName 0.12.1-alpha. Packaging check requires both WebP assets in the APK.
- The icon is not evidence of internet support. MT7601U radio calibration and physical testing are still pending.

Asset git blob: a98107476b7f6e179e9a59fabd1d240b7c80b78d

## v0.13.0-alpha — Midnight dark interface
Dark Material parent applies to launcher window, native dialogs, spinner and input controls. Near-black navy background, raised navy cards, teal accents, separate status / adapters / radio lab / diagnostic sections, readable log panel, 48dp minimum action buttons and disabled/ripple states. Device actions remain disabled during busy/VPN sessions, including buttons nested in cards. Stop action appears when VPN is active. Full connection consent text stays inside a scrollable dialog form; keyboard uses resize mode. No changes to user-provided logo asset, driver selection or permission/credential behavior. Static palette contrast checks cover nine foreground/background combinations (minimum 4.5:1). No screenshot or real-device visual test performed. Android build/lint and regression CI pending.
