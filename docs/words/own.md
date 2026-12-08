# Words: the glass outside the app (widget, screensaver, live wallpaper)

Drafts for the author. Strings live in `app/src/main/res/values/strings_own.xml`.

| key | iOS words | Android draft |
|---|---|---|
| `widget_name` | Glass | Glass (the same) |
| `widget_description` | The glass for where you are, redrawn every ten minutes with north at the top. It reads the location iOS already has and keeps none of it. | The glass for where you are, redrawn every thirty minutes with north at the top. It reads the place Glass keeps on this phone, and sends nothing. |
| `widget_glass` | The glass, north at the top | The glass, north at the top (the same) |
| `dream_name` | (none: new) | Glass |
| `dream_description` | (none: new) | The glass while your phone charges, with north at the top. It dims, and it sends nothing. |
| `wallpaper_name` | (none: new) | Glass |
| `wallpaper_description` | (none: new) | The glass behind your apps, turning with the compass. It rests when your phone is still, and stops under Battery Saver. It sends nothing. |

Why the widget's words differ: Android's least update is thirty minutes, and the widget reads the rounded place the
app already keeps in its own records (it asks Android for no location itself).

Not written here, for whoever builds the settings screen: the row that opens Android's wallpaper screen
(`openWallpaperPicker`) needs a label and a line for a phone with no such screen. Suggested drafts: "Set as wallpaper"
and "This phone has no live wallpapers."
