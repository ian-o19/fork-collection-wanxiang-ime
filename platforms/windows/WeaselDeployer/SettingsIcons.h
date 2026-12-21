#pragma once

#include <windows.h>
#include <cstdint>
#include <list>

#include "SettingsIconRaster.h"

#pragma comment(lib, "msimg32.lib")

namespace settings_icons {

// Cache native-sized, premultiplied BGRA images by glyph, physical size and
// theme color. Settings uses a single UI thread; a thread-local cache also
// prevents one thread from selecting another thread's bitmap into a DC.
class IconCache {
 public:
  IconCache() = default;
  IconCache(const IconCache&) = delete;
  IconCache& operator=(const IconCache&) = delete;
  ~IconCache() {
    if (source_) DeleteDC(source_);
  }

  HBITMAP Get(Glyph glyph, int size, COLORREF color) {
    color &= 0x00ffffff;
    for (auto it = entries_.begin(); it != entries_.end(); ++it) {
      if (it->glyph == glyph && it->size == size && it->color == color) {
        entries_.splice(entries_.begin(), entries_, it);
        return entries_.front().bitmap;
      }
    }
    const auto alpha = Rasterize(glyph, size);
    if (alpha.empty()) return nullptr;

    entries_.emplace_front();
    auto& entry = entries_.front();
    BITMAPINFO info{};
    info.bmiHeader.biSize = sizeof(BITMAPINFOHEADER);
    info.bmiHeader.biWidth = size;
    info.bmiHeader.biHeight = -size;
    info.bmiHeader.biPlanes = 1;
    info.bmiHeader.biBitCount = 32;
    info.bmiHeader.biCompression = BI_RGB;
    void* bits = nullptr;
    entry.bitmap = CreateDIBSection(nullptr, &info, DIB_RGB_COLORS, &bits, nullptr, 0);
    if (!entry.bitmap || !bits) {
      entries_.pop_front();
      return nullptr;
    }
    entry.glyph = glyph;
    entry.size = size;
    entry.color = color;
    auto* pixels = static_cast<std::uint32_t*>(bits);
    const std::uint32_t r = GetRValue(color), g = GetGValue(color), b = GetBValue(color);
    for (std::size_t i = 0; i < alpha.size(); ++i) {
      const std::uint32_t a = alpha[i];
      pixels[i] = (a << 24) | (((r * a + 127) / 255) << 16) |
                  (((g * a + 127) / 255) << 8) | ((b * a + 127) / 255);
    }

    // Infrequent DPI or theme changes may leave older entries behind.
    // Bound both the bitmap bytes and the count of GDI handles.
    bytes_ += alpha.size() * sizeof(std::uint32_t);
    while (entries_.size() > kMaxEntries || bytes_ > kMaxBytes) {
      const auto old_size = static_cast<std::size_t>(entries_.back().size);
      bytes_ -= old_size * old_size * sizeof(std::uint32_t);
      entries_.pop_back();
    }
    return entry.bitmap;
  }

  void Draw(HDC dc, Glyph glyph, int x, int y, int size, COLORREF color) {
    if (!dc) return;
    auto bitmap = Get(glyph, size, color);
    if (!bitmap) return;
    if (!source_) source_ = CreateCompatibleDC(nullptr);
    if (!source_) return;
    const auto previous = SelectObject(source_, bitmap);
    if (!previous || previous == HGDI_ERROR) return;
    // Always blend one-to-one at the target DPI. No StretchBlt or integer
    // geometry rounding occurs, and existing background pixels are retained.
    BLENDFUNCTION blend{AC_SRC_OVER, 0, 255, AC_SRC_ALPHA};
    AlphaBlend(dc, x, y, size, size, source_, 0, 0, size, size, blend);
    SelectObject(source_, previous);
  }

 private:
  struct Entry {
    Glyph glyph = Glyph::None;
    int size = 0;
    COLORREF color = 0;
    HBITMAP bitmap = nullptr;
    ~Entry() { if (bitmap) DeleteObject(bitmap); }
  };
  static constexpr std::size_t kMaxEntries = 128;
  static constexpr std::size_t kMaxBytes = 4 * 1024 * 1024;
  std::list<Entry> entries_;
  std::size_t bytes_ = 0;
  HDC source_ = nullptr;
};

inline void Draw(HDC dc, Glyph icon, int x, int y, int size, COLORREF color) {
  static thread_local IconCache cache;
  cache.Draw(dc, icon, x, y, size, color);
}

}  // namespace settings_icons
