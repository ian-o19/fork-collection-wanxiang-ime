#pragma once

#include "../resource/settings-icons/paths.generated.h"

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace settings_icons {

// Render the union of all round-capped strokes at the actual pixel size.
// Work in an 8x sample grid and resolve coverage once: overlapping strokes
// never darken junctions, and fractional coordinates survive small DPI sizes.
// No Win32 resources or rendering libraries are needed for this part.
inline constexpr int kMaxIconSize = 256;
inline std::vector<std::uint8_t> Rasterize(Glyph glyph, int size) {
  const auto index = static_cast<std::size_t>(glyph);
  if (!index || index >= sizeof(geometry::kShapes) / sizeof(geometry::kShapes[0]) ||
      size < 8 || size > kMaxIconSize) {
    return {};
  }

  constexpr int kSamples = 8;
  constexpr int kArea = kSamples * kSamples;
  const int extent = size * kSamples;
  const float scale = static_cast<float>(extent) / 24.0f;
  const auto& shape = geometry::kShapes[index];
  const float radius = shape.width * scale * 0.5f;
  const float radius_squared = radius * radius;
  std::vector<std::uint8_t> covered(static_cast<std::size_t>(extent) * extent);

  for (std::size_t i = 0; i < shape.count; ++i) {
    const auto& stroke = geometry::kStrokes[shape.offset + i];
    const float x1 = stroke.x1 * scale, y1 = stroke.y1 * scale;
    const float x2 = stroke.x2 * scale, y2 = stroke.y2 * scale;
    const float vx = x2 - x1, vy = y2 - y1;
    const float length_squared = vx * vx + vy * vy;
    const float inverse = length_squared > 0 ? 1.0f / length_squared : 0.0f;
    const int left = (std::max)(0, static_cast<int>(std::floor((std::min)(x1, x2) - radius)));
    const int top = (std::max)(0, static_cast<int>(std::floor((std::min)(y1, y2) - radius)));
    const int right = (std::min)(extent, static_cast<int>(std::ceil((std::max)(x1, x2) + radius)));
    const int bottom = (std::min)(extent, static_cast<int>(std::ceil((std::max)(y1, y2) + radius)));
    for (int y = top; y < bottom; ++y) {
      auto* row = covered.data() + static_cast<std::size_t>(y) * extent;
      const float dy = y + 0.5f - y1;
      for (int x = left; x < right; ++x) {
        if (row[x]) continue;
        const float dx = x + 0.5f - x1;
        const float t = (std::clamp)((dx * vx + dy * vy) * inverse, 0.0f, 1.0f);
        const float ax = dx - t * vx, ay = dy - t * vy;
        row[x] = ax * ax + ay * ay <= radius_squared;
      }
    }
  }

  std::vector<std::uint8_t> alpha(static_cast<std::size_t>(size) * size);
  for (int y = 0; y < size; ++y) {
    for (int x = 0; x < size; ++x) {
      unsigned sum = 0;
      for (int sy = 0; sy < kSamples; ++sy) {
        const auto* row = covered.data() +
            static_cast<std::size_t>(y * kSamples + sy) * extent + x * kSamples;
        for (int sx = 0; sx < kSamples; ++sx) sum += row[sx];
      }
      alpha[static_cast<std::size_t>(y) * size + x] =
          static_cast<std::uint8_t>((sum * 255 + kArea / 2) / kArea);
    }
  }
  return alpha;
}

}  // namespace settings_icons
