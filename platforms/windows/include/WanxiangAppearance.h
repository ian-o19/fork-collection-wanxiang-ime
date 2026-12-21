#pragma once

#include <windows.h>

namespace weasel {

// Shell/settings chrome only: candidate themes own their colors separately.
// A gray helper makes accidental green/blue tints impossible in this palette.
inline constexpr COLORREF ChromeGray(BYTE value) {
  return RGB(value, value, value);
}

struct SettingsPalette {
  COLORREF accent = ChromeGray(36);
  COLORREF selection = ChromeGray(233);
  COLORREF header = ChromeGray(255);
  COLORREF sidebar = ChromeGray(244);
  COLORREF canvas = ChromeGray(248);
  COLORREF surface = ChromeGray(255);
  COLORREF ink = ChromeGray(34);
  COLORREF muted = ChromeGray(99);
  COLORREF border = ChromeGray(222);
  COLORREF field_border = ChromeGray(140);
  COLORREF hover = ChromeGray(241);
  COLORREF pressed = ChromeGray(225);
  COLORREF on_accent = ChromeGray(255);
  COLORREF selected_text = ChromeGray(23);
  COLORREF heading = ChromeGray(23);
  COLORREF accent_hover = ChromeGray(58);
  COLORREF accent_pressed = ChromeGray(17);
  COLORREF error = ChromeGray(23);
  COLORREF menu_icon = ChromeGray(55);
  COLORREF menu_border = ChromeGray(148);
  COLORREF separator = ChromeGray(229);
};

inline constexpr SettingsPalette MonochromeSettingsPalette(bool dark) {
  SettingsPalette p;
  if (dark) {
    p.accent = ChromeGray(232);
    p.selection = ChromeGray(54);
    p.header = ChromeGray(32);
    p.sidebar = ChromeGray(29);
    p.canvas = ChromeGray(22);
    p.surface = ChromeGray(36);
    p.ink = ChromeGray(238);
    p.muted = ChromeGray(172);
    p.border = ChromeGray(64);
    p.field_border = ChromeGray(128);
    p.hover = ChromeGray(45);
    p.pressed = ChromeGray(60);
    p.on_accent = ChromeGray(24);
    p.selected_text = p.heading = ChromeGray(250);
    p.accent_hover = ChromeGray(246);
    p.accent_pressed = ChromeGray(205);
    p.error = ChromeGray(250);
    p.menu_icon = ChromeGray(216);
    p.menu_border = ChromeGray(119);
    p.separator = ChromeGray(65);
  }
  return p;
}

inline bool ChromeHighContrast() {
  HIGHCONTRASTW hc{sizeof(hc)};
  return SystemParametersInfoW(SPI_GETHIGHCONTRAST, sizeof(hc), &hc, 0) &&
         (hc.dwFlags & HCF_HIGHCONTRASTON);
}

inline SettingsPalette NativeSettingsPalette(bool dark, bool high_contrast) {
  auto p = MonochromeSettingsPalette(dark);
  if (high_contrast) {
    // Accessibility takes precedence over the normal monochrome aesthetic.
    p.canvas = p.surface = p.sidebar = GetSysColor(COLOR_WINDOW);
    p.ink = p.heading = p.error = p.menu_icon = GetSysColor(COLOR_WINDOWTEXT);
    p.muted = GetSysColor(COLOR_GRAYTEXT);
    p.border = p.field_border = p.menu_border = p.separator = GetSysColor(COLOR_WINDOWTEXT);
    p.accent = p.header = p.selection = p.accent_hover = p.accent_pressed =
        GetSysColor(COLOR_HIGHLIGHT);
    p.on_accent = p.selected_text = GetSysColor(COLOR_HIGHLIGHTTEXT);
    p.hover = p.pressed = GetSysColor(COLOR_BTNFACE);
  }
  return p;
}

// Navigation uses its existing rounded border for visible keyboard focus,
// never an extra Win32 XOR/dotted rectangle. With hidden focus cues, keep the
// selection fill and left indicator without an additional outline.
inline constexpr COLORREF NavigationBorder(const SettingsPalette& p,
                                           COLORREF background,
                                           UINT item_state,
                                           UINT ui_state,
                                           bool selected,
                                           bool high_contrast) {
  const bool show_focus = (item_state & ODS_FOCUS) &&
                          !(item_state & (ODS_NOFOCUSRECT | ODS_DISABLED)) &&
                          !(ui_state & UISF_HIDEFOCUS);
  if (!show_focus) return background;
  if (high_contrast) return selected ? p.selected_text : p.ink;
  return p.muted;
}

struct MenuPalette {
  COLORREF background, text, muted, icon, border, selected, separator;
  bool high_contrast;
};

inline constexpr MenuPalette MonochromeMenuPalette(bool dark) {
  const auto p = MonochromeSettingsPalette(dark);
  return {p.surface, p.ink, p.muted, p.menu_icon, p.menu_border, p.selection,
          p.separator, false};
}

inline MenuPalette NativeMenuPalette(bool dark) {
  if (ChromeHighContrast()) {
    return {GetSysColor(COLOR_MENU), GetSysColor(COLOR_MENUTEXT),
            GetSysColor(COLOR_GRAYTEXT), GetSysColor(COLOR_MENUTEXT),
            GetSysColor(COLOR_WINDOWTEXT), GetSysColor(COLOR_HIGHLIGHT),
            GetSysColor(COLOR_WINDOWTEXT), true};
  }
  return MonochromeMenuPalette(dark);
}

}  // namespace weasel
