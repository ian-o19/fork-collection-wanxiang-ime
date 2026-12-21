# Settings interface color palettes

`app/src/main/res/values/styles_settings_ui_palettes.xml` contains generated role tables for the Material 3 Expressive
settings shell. The app does not include MCU as a runtime dependency. Android selects one
complete light or dark theme before an app-owned settings Activity creates its views.
Generated light and dark styles inherit `Theme.FcitxSettings.Base.Light` and
`Theme.FcitxSettings.Base.Dark`; those base styles in `themes.xml` bridge legacy Android
color attributes to the active Material 3 roles for existing settings editors.

## Source and parameters

- Generator source: `PaletteGenerator.java` in this directory.
- Material Color Utilities source: Google `material-color-utilities/java` at
  `dd62982dfdefdfc9232ce8d76e122fb1c6d188ae` (2026-10-18).
- License: `LICENSE-Material-Color-Utilities.txt`.
- Platform: `PHONE`.
- Settings use standard contrast `0.0`; medium `0.5` and high `1.0` remain internal variants for contrast checks and accessibility work.
- Generated color families use NEUTRAL + SPEC_2025 with the primary seed; compatibility uses TONAL_SPOT + SPEC_2021.
- Color style and contrast are no longer user-selectable settings.
- Seeds and exact IDs are recorded in `palette-manifest.json`.

The `compat` roles adapt the long-standing Fcitx purple seed `#6200EE` into a complete
Material 3 role set. This records the old color intent; it does not claim that the previous
Material Components theme used the SPEC_2021 algorithm.

## Regenerate

Check out the pinned MCU revision and compile its `java` source tree with the upstream
AndroidX annotation and Error Prone annotation artifacts available on the classpath. Then
compile this generator against those classes and run it with the app values directory:

```sh
javac -source 17 -target 17 -cp "$MCU_CLASSES" -d "$MCU_CLASSES" \
  tools/settings-ui-palettes/PaletteGenerator.java
java -cp "$MCU_CLASSES" PaletteGenerator app/src/main/res/values
```

The generated XML is committed so ordinary app builds need neither the MCU checkout nor
the generator classes. Role values are inlined into each style rather than exported as individually named colors.
The appearance preview inflates the same complete theme as an Activity, including system
Monet and forced light/dark mode. This avoids approximating system tone values and reduces
the resource table while preserving all palette choices.

Keep the resource shrinker rules in `app/src/main/res/raw/keep.xml`
in sync if resource names or prefixes change.

## Wanxiang Morandi green

The fixed `morandi.brand` palette is maintained separately in
`app/src/main/res/values/styles_settings_ui_morandi.xml`. Its reference is the
[Wanxiang documentation stylesheet](https://github.com/amzxyz/rime-wanxiang/blob/acf1ccda4592c26d5699b57861e6fa5fc9d65464/docs/stylesheets/extra.css):
brand green `#61A165`, surface `#F0F5F1`, ink `#2D382E`, and green scale.
Light primary controls use `#3B683F` for text contrast. Dark mode retains the documentation's `#1A201C` surface and `#D3DFD4` ink;
additional surface roles and contrast variants are authored for the app. The fixed palette
preserves its identity independently of the generated palettes, while supporting
all three contrast levels and inheriting the corresponding error roles. Running the
generator does not overwrite this separate file.
