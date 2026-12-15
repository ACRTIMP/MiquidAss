# Application icon

`miquidass-icon.svg` is the vector silhouette traced from the image supplied by the user on 2026-12-15. The source image's white background and horizontal edge bars are excluded. The interior negative space is retained. The SVG has a transparent background and uses `currentColor`.

Android uses `app/src/main/res/drawable/ic_launcher_foreground.xml`, the same outline in a 108 × 108 viewport. The silhouette fits inside a centered 64-unit circle so circular and other standard adaptive masks preserve the figure.

`app/src/main/res/mipmap-anydpi-v33/ic_launcher.xml` references this vector as both its foreground and monochrome layer. Ordinary icons use the system accent palette (light background, dark silhouette), avoiding launcher-dependent black rendering of a transparent adaptive background. Supported launchers can recolor the monochrome layer and supply a themed background when themed icons are enabled. The monochrome palette is launcher-controlled, independent of the app's Material 3 color scheme. Both `icon` and `roundIcon` use the adaptive resource. The app's minimum SDK is 34, so the v33 resource covers all supported devices. The SVG source itself remains transparent.

To change the ordinary background or silhouette color, edit `app/src/main/res/values/icon_colors.xml`. The monochrome layer uses the shape's alpha rather than this RGB color. ICO is not needed by the Android app.
