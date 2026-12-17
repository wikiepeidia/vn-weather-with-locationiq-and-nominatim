---
name: sky-widget
description: Use when changing, testing or merging around the fork's Sky home-screen widget (SkyWidgetIMP, WidgetSkyProvider, widget_sky* resources), its sizes, colors, scenery or weather animations.
---

# Sky widget

The fork's own forecast widget ("Bầu trời – Dự báo"). Preview: `docs/SkyWidget.png`, `docs/SkyWidget.gif`.

- Code: `remoteviews/presenters/SkyWidgetIMP.kt`, `background/receiver/widget/WidgetSkyProvider.kt`. Resources: `widget_sky*` in layout, drawable, anim, values, values-night, values-vi, xml. Tests: `SkyWidgetTest`.
- Only two upstream files are touched: the receiver in `AndroidManifest.xml` and the update call in `RefreshHelper.kt`. Leave upstream's Material You widgets alone.

## Owner's choices

- Ward name only, never the city. Long names shrink or wrap ("Phường Văn Miếu - Quốc Tử Giám"). Never change the geocoding for the widget.
- White text in light **and** dark mode: vivid skies in light, deep skies in dark. Keep 4.5:1 contrast, also over clouds, fog and dust.
- System font only: never set a `fontFamily`, it ignores the font chosen on Samsung phones.
- Low temperature first, then high (16° 17°). High bold and bright, low regular and dimmed (`widget_sky_text_low`, the one text allowed below 4.5:1, at least 3:1).
- No empty space in big sizes: the scenery grows and more days appear.
- All 12 `WeatherCode`s have a sky and an animation. The two `when` blocks have no `else`, so a new upstream type fails to compile until it gets one.

## Traps

- RemoteViews only: no custom views, at most 16 sizes in the map.
- Android 12+ gets every size at once; older versions pick one in `getSkyWidgetSize`.
- The launcher reuses views: always set or clear every field, also without weather.
- Animations stop when system animations are off or in battery saver.
- Cells differ per launcher: 2 cells are about 134dp on 5 columns and 160dp on 4.
