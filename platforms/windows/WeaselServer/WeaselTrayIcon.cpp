#include "stdafx.h"
#include "WeaselTrayIcon.h"
#include <atlstr.h>

// nasty
#include <resource.h>
#include <InputModeIcon.h>
#include <WanxiangMenu.h>
#include <WanxiangMaintenance.h>
#include <WeaselUtility.h>

// Select the icon's native small-size frame. Shared resource handles remain
// valid for taskbar recreation and don't need to be destroyed after SetIcon.
static HICON LoadSmallModeIcon(UINT id) {
  return (HICON)LoadImageW(GetModuleHandle(NULL), MAKEINTRESOURCEW(id),
                          IMAGE_ICON, GetSystemMetrics(SM_CXSMICON),
                          GetSystemMetrics(SM_CYSMICON), LR_SHARED);
}

WeaselTrayIcon::WeaselTrayIcon(weasel::UI& ui)
    : m_style(ui.style()),
      m_status(ui.status()),
      m_mode(INITIAL),
      m_schema_zhung_icon(),
      m_schema_ascii_icon(),
      m_disabled(false) {}

UINT WeaselTrayIcon::TrackContextMenu(HMENU menu, HWND owner, POINT point) {
  if (weasel::MaintenanceOperationActive()) {
    EnableMenuItem(menu, ID_WEASELTRAY_DEPLOY, MF_BYCOMMAND | MF_GRAYED);
    EnableMenuItem(menu, ID_WEASELTRAY_SYNC, MF_BYCOMMAND | MF_GRAYED);
  }
  return weasel::TrackWanxiangPopupMenu(menu, owner, point, IsSystemDarkMode());
}

BOOL WeaselTrayIcon::Create(HWND hTargetWnd) {
  HMODULE hModule = GetModuleHandle(NULL);
  m_dark_taskbar = IsSystemDarkMode();
  HICON icon = LoadSmallModeIcon(
      weasel::InputModeIconId(weasel::InputMode::Chinese, m_dark_taskbar));
  BOOL bRet =
      CSystemTray::Create(hModule, NULL, WM_WEASEL_TRAY_NOTIFY,
                          get_weasel_ime_name().c_str(), icon, IDR_MENU_POPUP);
  if (hTargetWnd) {
    SetTargetWnd(hTargetWnd);
  }
  if (!m_style.display_tray_icon) {
    RemoveIcon();
  } else {
    AddIcon();
  }
  return bRet;
}

void WeaselTrayIcon::RequestRefresh() {
  std::lock_guard<std::mutex> lock(m_state_mutex);
  if (!m_refresh_enabled) {
    return;
  }
  m_pending_state = WeaselTrayIconState::From(m_style, m_status);
  if (m_refresh_pending) {
    return;
  }
  m_refresh_pending = true;
  if (!::PostMessage(GetTargetWnd(), WM_WEASEL_SERVICE_NOTIFY, 0, 0)) {
    m_refresh_pending = false;
  }
}

void WeaselTrayIcon::ApplyRefresh(bool check_theme, bool force) {
  bool theme_changed = false;
  if (check_theme) {
    const bool dark = IsSystemDarkMode();
    theme_changed = dark != m_dark_taskbar;
    m_dark_taskbar = dark;
  }
  WeaselTrayIconState state;
  {
    std::lock_guard<std::mutex> lock(m_state_mutex);
    if ((!m_refresh_pending && !theme_changed && !force) || !m_refresh_enabled ||
        !m_pending_state.valid) {
      return;
    }
    state = m_pending_state;
    m_refresh_pending = false;
    m_refresh_in_progress = true;
  }
  Refresh(state, theme_changed || force);
  {
    std::lock_guard<std::mutex> lock(m_state_mutex);
    m_refresh_in_progress = false;
  }
  m_state_cv.notify_all();
}

void WeaselTrayIcon::DisableRefresh() {
  std::unique_lock<std::mutex> lock(m_state_mutex);
  m_refresh_enabled = false;
  m_refresh_pending = false;
  m_state_cv.wait(lock, [this] { return !m_refresh_in_progress; });
}

void WeaselTrayIcon::Refresh(const WeaselTrayIconState& state,
                             bool force_icon) {
  if (!state.display_tray_icon &&
      !state.disabled)  // display notification when deploying
  {
    if (m_mode != INITIAL) {
      RemoveIcon();
      m_mode = INITIAL;
    }
    m_disabled = false;
    return;
  }
  const auto input_mode = weasel::SelectInputMode(state.ascii_mode, state.caps_lock);
  const WeaselTrayMode mode =
      state.disabled ? DISABLED
      : input_mode == weasel::InputMode::Chinese ? ZHUNG
      : input_mode == weasel::InputMode::Uppercase ? ASCII_UPPER
                                                   : ASCII;
  if (force_icon || mode != m_mode ||
      m_schema_zhung_icon != state.current_zhung_icon ||
      m_schema_ascii_icon != state.current_ascii_icon) {
    ShowIcon();
    m_mode = mode;
    m_schema_zhung_icon = state.current_zhung_icon;
    m_schema_ascii_icon = state.current_ascii_icon;
    const auto& custom = mode == ZHUNG ? m_schema_zhung_icon : m_schema_ascii_icon;
    const UINT id = state.disabled
                        ? IDI_RELOAD
                        : weasel::InputModeIconId(input_mode, m_dark_taskbar);
    if ((mode != ZHUNG && mode != ASCII) || custom.empty() ||
        !SetIcon(custom.c_str()))
      SetIcon(LoadSmallModeIcon(id));

    // A disabled tray icon is still useful, but the lifecycle notice owns
    // deployment/sync feedback; do not emit a one-shot shell balloon.
    m_disabled = mode == DISABLED;
  } else if (!Visible()) {
    ShowIcon();
  }
}
