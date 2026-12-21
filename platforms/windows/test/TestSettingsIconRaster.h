#pragma once

#include "../WeaselDeployer/SettingsIconRaster.h"
#include <cassert>
#include <cstdint>
#include <set>

inline void TestSettingsIconRaster() {
  using settings_icons::Glyph;
  using settings_icons::Rasterize;
  assert(Rasterize(Glyph::None, 19).empty());
  assert(Rasterize(static_cast<Glyph>(999), 19).empty());
  assert(Rasterize(Glyph::Palette, 0).empty());
  assert(Rasterize(Glyph::Palette, settings_icons::kMaxIconSize + 1).empty());
  for (int size : {14, 16, 19, 20, 24, 30, 32, 38, 48, 64, 96, 128, 256}) {
    std::set<std::uint64_t> hashes;
    for (int i = static_cast<int>(Glyph::Palette); i <= static_cast<int>(Glyph::External); ++i) {
      const auto mask = Rasterize(static_cast<Glyph>(i), size);
      assert(mask.size() == static_cast<std::size_t>(size) * size);
      bool transparent = false, antialias = false, readable = false;
      std::uint64_t hash = 1469598103934665603ULL;
      for (const auto alpha : mask) {
        transparent |= alpha == 0;
        antialias |= alpha > 0 && alpha < 255;
        readable |= alpha >= 128;
        hash = (hash ^ alpha) * 1099511628211ULL;
      }
      assert(transparent && antialias && readable);
      assert(mask.front() == 0 && mask[size - 1] == 0 &&
             mask[mask.size() - size] == 0 && mask.back() == 0);
      assert(hashes.insert(hash).second);
      assert(mask == Rasterize(static_cast<Glyph>(i), size));
    }
  }
}
