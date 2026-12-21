#pragma once

#include <WanxiangMaintenance.h>
#include <WanxiangMenu.h>
#include <shellapi.h>
#include <filesystem>
#include <optional>
#include <string>
#include <cwchar>
#pragma comment(lib, "shell32.lib")
#pragma comment(lib, "advapi32.lib")

namespace weasel {

inline constexpr wchar_t kSyncResultNoticeClass[] = L"WanxiangSyncResultNotice";
inline constexpr ULONG_PTR kSyncResultCopyData = 0x57585352;  // WXSR
inline constexpr int kSyncResultOpenId = 101;
inline constexpr int kSyncResultTitleId = 102;

// WM_COPYDATA copies the UTF-16 directory across processes. No pointer is
// retained; the receiving UI owns its copy. Keep this separate from queued
// maintenance transitions so an actual completed result cannot be timed out.
inline bool SendSyncCompletion(const std::filesystem::path& directory) {
  const HWND window = FindWindowW(kMaintenanceNoticeClass, nullptr);
  const auto path = directory.wstring();
  if (!window || path.size() >= 32768) return false;
  COPYDATASTRUCT data{kSyncResultCopyData,
      static_cast<DWORD>((path.size() + 1) * sizeof(wchar_t)),
      const_cast<wchar_t*>(path.c_str())};
  DWORD_PTR accepted = 0;
  return SendMessageTimeoutW(window, WM_COPYDATA, 0, reinterpret_cast<LPARAM>(&data),
                             SMTO_ABORTIFHUNG | SMTO_BLOCK, 2000, &accepted) && accepted;
}

inline std::optional<std::filesystem::path> DecodeSyncCompletion(const COPYDATASTRUCT* data) {
  if (!data || data->dwData != kSyncResultCopyData || !data->lpData ||
      data->cbData < sizeof(wchar_t) || data->cbData > 32768 * sizeof(wchar_t) ||
      data->cbData % sizeof(wchar_t)) return std::nullopt;
  const auto* text = static_cast<const wchar_t*>(data->lpData);
  const size_t length = data->cbData / sizeof(wchar_t);
  if (text[length - 1] != L'\0' || std::wmemchr(text, L'\0', length - 1))
    return std::nullopt;
  std::filesystem::path path(std::wstring(text, length - 1));
  if (!path.empty() && !path.is_absolute()) return std::nullopt;
  return path;
}

// Persistent nonactivating result, with the same footprint as deployment.
// The directory is retained solely for the Open action, not drawn as text.
class SyncResultNotice {
 public:
  SyncResultNotice() = default;
  ~SyncResultNotice() { Destroy(); }
  SyncResultNotice(const SyncResultNotice&) = delete;
  SyncResultNotice& operator=(const SyncResultNotice&) = delete;

  bool Show(const std::filesystem::path& directory) {
    if (!Create()) return false;
    directory_ = directory;
    POINT point{};
    GetCursorPos(&point);
    dpi_ = MenuDpi(point);
    MONITORINFO info{sizeof(info)};
    if (!GetMonitorInfoW(MonitorFromPoint(point, MONITOR_DEFAULTTONEAREST), &info))
      SystemParametersInfoW(SPI_GETWORKAREA, 0, &info.rcWork, 0);
    const int width = (std::min)(Px(kMaintenanceNoticeWidthDip),
                                 static_cast<int>(info.rcWork.right - info.rcWork.left));
    const int height = (std::min)(Px(kMaintenanceNoticeHeightDip),
                                  static_cast<int>(info.rcWork.bottom - info.rcWork.top));
    const int margin = Px(12), button_height = Px(24);
    const int button_y = height - Px(8) - button_height;
    SetWindowTextW(title_, directory_.empty() ? L"同步完成（目录不可用）" : L"已完成同步");
    EnableWindow(open_, !directory_.empty());
    PrepareAppearance();
    MoveWindow(title_, Px(43), Px(7), width - Px(53), Px(23), TRUE);
    MoveWindow(ok_, width - margin - Px(54), button_y, Px(54), button_height, TRUE);
    MoveWindow(open_, width - margin - Px(158), button_y, Px(96), button_height, TRUE);
    HRGN region = MenuOutlineRegion(width, height, Px(12));
    if (region && !SetWindowRgn(window_, region, FALSE)) DeleteObject(region);
    SetWindowPos(window_, HWND_TOPMOST,
        (std::max)(info.rcWork.left, info.rcWork.right - width - Px(12)),
        (std::max)(info.rcWork.top, info.rcWork.bottom - height - Px(12)),
        width, height, SWP_NOACTIVATE | SWP_SHOWWINDOW);
    InvalidateRect(window_, nullptr, TRUE);
    return true;
  }

  bool Visible() const { return window_ && IsWindowVisible(window_); }
  void Hide() { if (window_) ShowWindow(window_, SW_HIDE); }
  void Destroy() {
    if (window_) DestroyWindow(window_);
    window_ = title_ = open_ = ok_ = nullptr;
    if (icon_) DeleteObject(icon_);
    icon_ = nullptr;
    if (font_) DeleteObject(font_);
    if (title_font_) DeleteObject(title_font_);
    if (brush_) DeleteObject(brush_);
    font_ = title_font_ = nullptr;
    brush_ = nullptr;
  }

  // Only used by an offline menu invocation; the normal server and settings
  // paths keep their existing message loops and never block on this notice.
  void WaitUntilDismissed() {
    MSG msg{};
    while (Visible()) {
      const BOOL received = GetMessageW(&msg, nullptr, 0, 0);
      if (received <= 0) {
        if (!received) PostQuitMessage(static_cast<int>(msg.wParam));
        break;
      }
      TranslateMessage(&msg);
      DispatchMessageW(&msg);
    }
  }

 private:
  HWND window_ = nullptr, title_ = nullptr, open_ = nullptr, ok_ = nullptr;
  UINT dpi_ = 96;
  HFONT font_ = nullptr, title_font_ = nullptr;
  HBRUSH brush_ = nullptr;
  HBITMAP icon_ = nullptr;
  MenuPalette palette_{};
  std::filesystem::path directory_;

  int Px(int value) const { return (std::max)(1, MulDiv(value, dpi_, 96)); }
  HWND Child(const wchar_t* cls, const wchar_t* text, DWORD style, int id = 0) {
    return CreateWindowExW(0, cls, text, WS_CHILD | WS_VISIBLE | style,
        0, 0, 1, 1, window_, reinterpret_cast<HMENU>(static_cast<INT_PTR>(id)),
        GetModuleHandleW(nullptr), nullptr);
  }
  bool Create() {
    if (window_) return true;
    WNDCLASSW wc{};
    wc.hInstance = GetModuleHandleW(nullptr);
    wc.lpfnWndProc = WindowProc;
    wc.hCursor = LoadCursorW(nullptr, MAKEINTRESOURCEW(32512));
    wc.lpszClassName = kSyncResultNoticeClass;
    if (!RegisterClassW(&wc) && GetLastError() != ERROR_CLASS_ALREADY_EXISTS) return false;
    window_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_TOPMOST | WS_EX_NOACTIVATE,
        kSyncResultNoticeClass, L"已完成同步", WS_POPUP | WS_CLIPCHILDREN,
        0, 0, 1, 1, nullptr, nullptr, wc.hInstance, this);
    if (!window_) return false;
    title_ = Child(L"STATIC", L"已完成同步", SS_LEFT | SS_NOPREFIX, kSyncResultTitleId);
    open_ = Child(L"BUTTON", L"打开文件夹", BS_OWNERDRAW, kSyncResultOpenId);
    ok_ = Child(L"BUTTON", L"确定", BS_OWNERDRAW, IDOK);
    if (title_ && open_ && ok_) return true;
    Destroy();
    return false;
  }

  void PrepareAppearance() {
    DWORD light = 1, size = sizeof(light);
    RegGetValueW(HKEY_CURRENT_USER,
        L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
        L"SystemUsesLightTheme", RRF_RT_REG_DWORD, nullptr, &light, &size);
    palette_ = NativeMenuPalette(!light);
    if (icon_) DeleteObject(icon_);
    icon_ = CreateMenuIcon(ID_WEASELTRAY_SYNC, Px(22), palette_.icon);
    HFONT old_font = font_, old_title = title_font_;
    HBRUSH old_brush = brush_;
    font_ = CreateFontW(-Px(12), 0, 0, 0, FW_NORMAL, FALSE, FALSE, FALSE,
        DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS, CLEARTYPE_QUALITY,
        DEFAULT_PITCH, L"Microsoft YaHei UI");
    title_font_ = CreateFontW(-Px(14), 0, 0, 0, FW_SEMIBOLD, FALSE, FALSE, FALSE,
        DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS, CLEARTYPE_QUALITY,
        DEFAULT_PITCH, L"Microsoft YaHei UI");
    brush_ = CreateSolidBrush(palette_.background);
    for (HWND child : {title_, open_, ok_})
      SendMessageW(child, WM_SETFONT, reinterpret_cast<WPARAM>(
          child == title_ ? title_font_ : font_), TRUE);
    if (old_font) DeleteObject(old_font);
    if (old_title) DeleteObject(old_title);
    if (old_brush) DeleteObject(old_brush);
  }

  void DrawButton(const DRAWITEMSTRUCT& draw) {
    const bool disabled = (draw.itemState & ODS_DISABLED) != 0;
    const bool selected = (draw.itemState & ODS_SELECTED) != 0;
    RECT rect = draw.rcItem;
    const auto background = selected ? palette_.selected : palette_.background;
    HBRUSH brush = CreateSolidBrush(background);
    HBRUSH border = CreateSolidBrush(palette_.border);
    FillRect(draw.hDC, &rect, brush);
    FrameRect(draw.hDC, &rect, border);
    DeleteObject(brush);
    DeleteObject(border);
    SetBkMode(draw.hDC, TRANSPARENT);
    SetTextColor(draw.hDC, disabled ? palette_.muted :
        selected && palette_.high_contrast ? GetSysColor(COLOR_HIGHLIGHTTEXT) : palette_.text);
    auto old = SelectObject(draw.hDC, font_ ? font_ : GetStockObject(DEFAULT_GUI_FONT));
    DrawTextW(draw.hDC, draw.CtlID == IDOK ? L"确定" : L"打开文件夹",
              -1, &rect, DT_CENTER | DT_VCENTER | DT_SINGLELINE);
    SelectObject(draw.hDC, old);
  }

  void OpenDirectory() {
    if (directory_.empty() || !directory_.is_absolute()) return;
    const DWORD attributes = GetFileAttributesW(directory_.c_str());
    if (attributes != INVALID_FILE_ATTRIBUTES && (attributes & FILE_ATTRIBUTE_DIRECTORY) &&
        reinterpret_cast<INT_PTR>(ShellExecuteW(nullptr, L"open", directory_.c_str(),
                                                nullptr, nullptr, SW_SHOWNORMAL)) > 32) {
      Hide();
    } else {
      SetWindowTextW(title_, L"无法打开同步目录");
    }
  }

  static LRESULT CALLBACK WindowProc(HWND hwnd, UINT message, WPARAM w, LPARAM l) {
    auto* self = reinterpret_cast<SyncResultNotice*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));
    if (message == WM_NCCREATE) {
      self = static_cast<SyncResultNotice*>(reinterpret_cast<CREATESTRUCTW*>(l)->lpCreateParams);
      SetWindowLongPtrW(hwnd, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(self));
    }
    if (!self) return DefWindowProcW(hwnd, message, w, l);
    switch (message) {
      case WM_MOUSEACTIVATE: return MA_NOACTIVATE;
      case WM_CLOSE: self->Hide(); return 0;
      case WM_COMMAND:
        if (LOWORD(w) == IDOK && HIWORD(w) == BN_CLICKED) { self->Hide(); return 0; }
        if (LOWORD(w) == kSyncResultOpenId && HIWORD(w) == BN_CLICKED) {
          self->OpenDirectory(); return 0;
        }
        break;
      case WM_DRAWITEM:
        if (l) { self->DrawButton(*reinterpret_cast<DRAWITEMSTRUCT*>(l)); return TRUE; }
        break;
      case WM_CTLCOLORSTATIC:
        SetBkMode(reinterpret_cast<HDC>(w), TRANSPARENT);
        SetTextColor(reinterpret_cast<HDC>(w),
            reinterpret_cast<HWND>(l) == self->title_ ? self->palette_.text : self->palette_.muted);
        if (self->brush_) return reinterpret_cast<LRESULT>(self->brush_);
        break;
      case WM_SETTINGCHANGE:
      case WM_THEMECHANGED:
      case WM_SYSCOLORCHANGE:
        if (self->Visible()) {
          self->PrepareAppearance();
          InvalidateRect(hwnd, nullptr, TRUE);
        }
        return 0;
      case WM_ERASEBKGND: return 1;
      case WM_PAINT: {
        PAINTSTRUCT paint{};
        HDC dc = BeginPaint(hwnd, &paint);
        RECT rect{};
        GetClientRect(hwnd, &rect);
        PaintMenuFrame(dc, rect.right, rect.bottom, self->Px(12), self->Px(1),
                       self->palette_.background, self->palette_.border);
        if (self->icon_) {
          HDC source = CreateCompatibleDC(dc);
          if (source) {
            auto old = SelectObject(source, self->icon_);
            const int size = self->Px(22);
            BLENDFUNCTION blend{AC_SRC_OVER, 0, 255, AC_SRC_ALPHA};
            AlphaBlend(dc, self->Px(12), self->Px(9), size, size,
                       source, 0, 0, size, size, blend);
            SelectObject(source, old);
            DeleteDC(source);
          }
        }
        EndPaint(hwnd, &paint);
        return 0;
      }
      case WM_NCDESTROY:
        self->window_ = nullptr;
        SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
        break;
    }
    return DefWindowProcW(hwnd, message, w, l);
  }
};

}  // namespace weasel
