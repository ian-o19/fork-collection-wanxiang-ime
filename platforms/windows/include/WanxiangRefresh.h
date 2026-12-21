#pragma once
#include <windows.h>
#include <cwchar>

namespace weasel {

// A notification, not a command to terminate processes or unload DLLs.
// Each receiving window handles it on its own UI thread. Only our own
// language-bar and server windows on the current desktop are targeted.
inline constexpr wchar_t kLangBarThemeClassPrefix[] = L"WanxiangLangBarTheme_";

inline UINT AppearanceRefreshMessage() {
  static const UINT message =
      RegisterWindowMessageW(L"WanxiangIME.AppearanceRefresh.1");
  return message;
}

inline bool IsAppearanceWindowClass(const wchar_t* name,
                                    const wchar_t* server_class) {
  return wcscmp(name, server_class) == 0 ||
         wcsncmp(name, kLangBarThemeClassPrefix,
                 _countof(kLangBarThemeClassPrefix) - 1) == 0;
}

struct AppearanceRefreshTargets {
  UINT message;
  const wchar_t* server_class;
  unsigned posted = 0;
};

inline BOOL CALLBACK PostAppearanceRefresh(HWND hwnd, LPARAM data) {
  auto& targets = *reinterpret_cast<AppearanceRefreshTargets*>(data);
  wchar_t name[128]{};
  if (GetClassNameW(hwnd, name, _countof(name)) &&
      IsAppearanceWindowClass(name, targets.server_class) &&
      PostMessageW(hwnd, targets.message, 0, 0))
    ++targets.posted;
  return TRUE;
}

inline unsigned NotifyFrontendAppearance(const wchar_t* server_class) {
  const UINT message = AppearanceRefreshMessage();
  if (!message) return 0;
  AppearanceRefreshTargets targets{message, server_class};
  EnumWindows(PostAppearanceRefresh, reinterpret_cast<LPARAM>(&targets));
  return targets.posted;
}

}  // namespace weasel
