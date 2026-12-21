#pragma once
#include "resource.h"

namespace weasel {

enum class InputMode { Chinese, Lowercase, Uppercase };

// Caps Lock only distinguishes the two persistent English states.
// Shift is intentionally not considered a capitalization lock.
constexpr InputMode SelectInputMode(bool ascii_mode, bool caps_lock) {
  return !ascii_mode ? InputMode::Chinese
                    : caps_lock ? InputMode::Uppercase : InputMode::Lowercase;
}

// The argument describes the background, not the color of the glyph.
constexpr unsigned int InputModeIconId(InputMode mode,
                                       bool dark_background = false) {
  switch (mode) {
    case InputMode::Uppercase:
      return dark_background ? IDI_EN_UPPER_DARK : IDI_EN_UPPER;
    case InputMode::Lowercase:
      return dark_background ? IDI_EN_DARK : IDI_EN;
    default:
      return dark_background ? IDI_ZH_DARK : IDI_ZH;
  }
}

// ConvertKeyEvent sends the PRE-toggle LOCK_MASK for a Caps Lock keydown,
// but the current state for a release and for every other key.
constexpr bool CapsLockAfterKeyEvent(bool lock_mask,
                                     bool caps_key,
                                     bool release) {
  return caps_key && !release ? !lock_mask : lock_mask;
}

}  // namespace weasel
