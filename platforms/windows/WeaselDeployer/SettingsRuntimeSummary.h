#pragma once

#include <windows.h>
#include <WanxiangAppearance.h>
#include <cstddef>
#include <cstdint>
#include <string>

namespace settings_summary {

struct InputSummary {
  std::wstring label;
  std::string key;
};

// The runtime page owns the cache. 'original' is the acknowledged value;
// 'selected' may still be an unsaved or rejected draft.
template <typename RuntimePage>
InputSummary InputType(const RuntimePage& runtime) {
  if (!runtime.loaded) return {};
  for (const auto& group : runtime.groups) {
    if (group.id != "input_types") continue;
    InputSummary result;
    std::size_t count = 0;
    for (const auto& value : group.values) {
      if (!value.original) continue;
      if (count++ == 0) {
        result.label = value.label;
        result.key = value.value;
      }
    }
    if (count > 1 && !result.label.empty())
      result.label += L" +" + std::to_wstring(count - 1);
    return result;
  }
  return {};
}

struct Tone {
  COLORREF background, foreground;
};

// The input type is identified by its label, not a colored category.
// Keep all summary pills neutral and use system colors in high contrast.
inline Tone Colors(const std::string&, bool dark, bool high_contrast) {
  if (high_contrast)
    return {GetSysColor(COLOR_WINDOW), GetSysColor(COLOR_WINDOWTEXT)};
  const auto p = weasel::MonochromeSettingsPalette(dark);
  return {p.selection, p.selected_text};
}

}  // namespace settings_summary
