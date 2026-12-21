#include "stdafx.h"
#include <resource.h>
#include <InputModeIcon.h>
#include <WanxiangMenu.h>
#include <WanxiangMaintenance.h>
#include <WanxiangServiceControl.h>
#include <memory>
#include <WanxiangRefresh.h>
#include <new>
#include <shellapi.h>
#include "WeaselTSF.h"
#include "LanguageBar.h"
#include "CandidateList.h"
#include <WeaselUtility.h>

static const DWORD LANGBARITEMSINK_COOKIE = 0x42424242;

static HMENU LoadLanguageBarMenu() {
  const LANGID langid = get_language_id();
  const UINT resource = langid == TEXTSERVICE_LANGID_HANS ? IDR_MENU_POPUP_HANS :
                        langid == TEXTSERVICE_LANGID_HANT ? IDR_MENU_POPUP_HANT :
                        IDR_MENU_POPUP;
  return LoadMenuW(g_hInst, MAKEINTRESOURCEW(resource));
}

// Setup is a Win32 application; both TSF architectures read that registry view.
static LONG ReadWanxiangRoot(std::wstring& dir) {
  return RegGetStringValue(HKEY_LOCAL_MACHINE, WEASEL_REG_KEY, L"WanxiangRoot",
                           dir, KEY_WOW64_32KEY);
}

namespace {
struct MaintenanceMenuRequest {
  HMODULE module;
  UINT command;
};

DWORD WINAPI DispatchMaintenanceMenu(void* parameter) {
  HMODULE module = nullptr;
  {
    std::unique_ptr<MaintenanceMenuRequest> request(
        static_cast<MaintenanceMenuRequest*>(parameter));
    module = request->module;
    try {
      if (!weasel::MaintenanceOperationActive()) {
        DWORD response = 0;
        auto result = weasel::SendServiceControl(WEASEL_IPC_TRAY_COMMAND,
                                                  request->command, 0, &response);
        if (result == weasel::ControlReply::Missing) {
          // The service may have failed to start. Redeploy directly through
          // the same guarded maintenance entry, without opening settings.
          std::wstring root;
          if (ReadWanxiangRoot(root) != ERROR_SUCCESS ||
              !weasel::LaunchInstalledCommand(root, L"WanxiangDeployer.exe",
                  request->command == ID_WEASELTRAY_DEPLOY ? L"/deploy-menu" : L"/sync-menu"))
            MessageBoxW(nullptr, L"未能启动维护任务，请检查万象拼音安装路径。",
                        L"万象拼音", MB_OK | MB_ICONWARNING);
        } else if (result != weasel::ControlReply::Accepted || response == 0) {
          // Do not retry a request that may already have reached the server.
          if (!weasel::MaintenanceOperationActive())
            MessageBoxW(nullptr, L"输入服务未确认维护请求，请重启输入服务后重试。",
                        L"万象拼音", MB_OK | MB_ICONWARNING);
        }
      }
    } catch (...) {
      OutputDebugStringW(L"Wanxiang: maintenance menu dispatch failed.\n");
    }
  }
  // The TSF DLL may otherwise be unloaded while this worker is running.
  FreeLibraryAndExitThread(module, 0);
  return 0;
}

bool PostMaintenanceMenu(UINT command) {
  HMODULE module = nullptr;
  if (!GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS,
          reinterpret_cast<LPCWSTR>(&DispatchMaintenanceMenu), &module))
    return false;
  auto* request = new (std::nothrow) MaintenanceMenuRequest{module, command};
  if (!request) { FreeLibrary(module); return false; }
  HANDLE thread = CreateThread(nullptr, 0, DispatchMaintenanceMenu, request, 0, nullptr);
  if (!thread) {
    delete request;
    FreeLibrary(module);
    return false;
  }
  CloseHandle(thread);
  return true;
}
}  // namespace

static bool open(const std::wstring& path) {
  return (uintptr_t)ShellExecuteW(NULL, L"open", path.c_str(), NULL, NULL,
                                  SW_SHOWNORMAL) > 32;
}

CLangBarItemButton::CLangBarItemButton(com_ptr<WeaselTSF> pTextService,
                                       REFGUID guid,
                                       weasel::UIStyle& style)
    : _status(0),
      _style(style),
      _current_schema_zhung_icon(),
      _current_schema_ascii_icon() {
  DllAddRef();

  _pLangBarItemSink = NULL;
  _cRef = 1;
  _pTextService = pTextService;
  _guid = guid;
  ascii_mode = false;
  caps_lock = (::GetKeyState(VK_CAPITAL) & 1) != 0;
  _dark_taskbar = IsSystemDarkMode();
  StartThemeWatch();
}

CLangBarItemButton::~CLangBarItemButton() {
  StopThemeWatch();
  DllRelease();
}

namespace {
constexpr UINT WM_WANXIANG_THEME_REFRESH = WM_APP + 1;
}

void CLangBarItemButton::StartThemeWatch() {
  // A hidden top-level window receives WM_SETTINGCHANGE broadcasts even
  // when no candidate window is open. Message-only windows do not.
  _theme_window_class = weasel::kLangBarThemeClassPrefix +
      std::to_wstring(reinterpret_cast<ULONG_PTR>(this));
  WNDCLASSW wc = {};
  wc.lpfnWndProc = ThemeWindowProc;
  wc.hInstance = g_hInst;
  wc.lpszClassName = _theme_window_class.c_str();
  if (!RegisterClassW(&wc)) {
    _theme_window_class.clear();
    return;
  }
  _theme_window = CreateWindowExW(
      WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE, _theme_window_class.c_str(), L"",
      WS_POPUP, 0, 0, 0, 0, nullptr, nullptr, g_hInst, this);
  if (!_theme_window)
    StopThemeWatch();
}

void CLangBarItemButton::StopThemeWatch() {
  if (_theme_window) {
    DestroyWindow(_theme_window);
    _theme_window = nullptr;
  }
  if (!_theme_window_class.empty()) {
    UnregisterClassW(_theme_window_class.c_str(), g_hInst);
    _theme_window_class.clear();
  }
}

LRESULT CALLBACK CLangBarItemButton::ThemeWindowProc(
    HWND hwnd, UINT msg, WPARAM wparam, LPARAM lparam) {
  if (msg == WM_NCCREATE) {
    const auto* cs = reinterpret_cast<const CREATESTRUCTW*>(lparam);
    SetWindowLongPtrW(hwnd, GWLP_USERDATA,
                      reinterpret_cast<LONG_PTR>(cs->lpCreateParams));
  }
  auto* self = reinterpret_cast<CLangBarItemButton*>(
      GetWindowLongPtrW(hwnd, GWLP_USERDATA));
  if (msg == weasel::AppearanceRefreshMessage()) {
    // No IPC or composition changes in the cross-process notification.
    // Refresh even when the icon path and the system theme are unchanged.
    PostMessageW(hwnd, WM_WANXIANG_THEME_REFRESH, 1, 0);
    return 0;
  }
  switch (msg) {
    case WM_SETTINGCHANGE:
    case WM_THEMECHANGED:
    case WM_SYSCOLORCHANGE:
      // Notify TSF asynchronously; never call its sink during a shell broadcast.
      PostMessageW(hwnd, WM_WANXIANG_THEME_REFRESH, 0, 0);
      return 0;
    case WM_WANXIANG_THEME_REFRESH:
      if (self) {
        self->AddRef();
        self->RefreshIconTheme(wparam != 0);
        self->Release();
      }
      return 0;
    case WM_NCDESTROY:
      SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
      break;
  }
  return DefWindowProcW(hwnd, msg, wparam, lparam);
}

void CLangBarItemButton::RefreshIconTheme(bool force) {
  const bool dark = IsSystemDarkMode();
  if (!force && dark == _dark_taskbar)
    return;
  _dark_taskbar = dark;
  if (_pLangBarItemSink)
    _pLangBarItemSink->OnUpdate(TF_LBI_ICON);
}

STDMETHODIMP CLangBarItemButton::QueryInterface(REFIID riid, void** ppvObject) {
  if (ppvObject == NULL)
    return E_INVALIDARG;

  *ppvObject = NULL;
  if (IsEqualIID(riid, IID_IUnknown) || IsEqualIID(riid, IID_ITfLangBarItem) ||
      IsEqualIID(riid, IID_ITfLangBarItemButton))
    *ppvObject = (ITfLangBarItemButton*)this;
  else if (IsEqualIID(riid, IID_ITfSource))
    *ppvObject = (ITfSource*)this;

  if (*ppvObject) {
    AddRef();
    return S_OK;
  }
  return E_NOINTERFACE;
}

STDMETHODIMP_(ULONG) CLangBarItemButton::AddRef() {
  return ++_cRef;
}

STDMETHODIMP_(ULONG) CLangBarItemButton::Release() {
  LONG cr = --_cRef;
  assert(_cRef >= 0);
  if (_cRef == 0)
    delete this;
  return cr;
}

STDMETHODIMP CLangBarItemButton::GetInfo(TF_LANGBARITEMINFO* pInfo) {
  pInfo->clsidService = c_clsidTextService;
  pInfo->guidItem = _guid;
  // One click route: left switches mode; right opens our own popup.
  // Advertising the menu-button style as well creates a second shell menu.
  pInfo->dwStyle = TF_LBI_STYLE_BTN_BUTTON | TF_LBI_STYLE_SHOWNINTRAY;
  pInfo->ulSort = 1;
  lstrcpyW(pInfo->szDescription, L"Wanxiang Pinyin");
  return S_OK;
}

STDMETHODIMP CLangBarItemButton::GetStatus(DWORD* pdwStatus) {
  *pdwStatus = _status;
  return S_OK;
}

STDMETHODIMP CLangBarItemButton::Show(BOOL fShow) {
  if (fShow)
    RefreshIconTheme();
  SetLangbarStatus(TF_LBI_STATUS_HIDDEN, fShow ? FALSE : TRUE);
  return S_OK;
}

static LANGID GetActiveProfileLangId() {
  CComPtr<ITfInputProcessorProfileMgr> pInputProcessorProfileMgr;
  HRESULT hr = pInputProcessorProfileMgr.CoCreateInstance(
      CLSID_TF_InputProcessorProfiles, NULL, CLSCTX_ALL);
  if (FAILED(hr))
    return MAKELANGID(LANG_CHINESE, SUBLANG_CHINESE_SIMPLIFIED);

  TF_INPUTPROCESSORPROFILE profile;
  hr = pInputProcessorProfileMgr->GetActiveProfile(GUID_TFCAT_TIP_KEYBOARD,
                                                   &profile);
  if (FAILED(hr))
    return MAKELANGID(LANG_CHINESE, SUBLANG_CHINESE_SIMPLIFIED);
  return profile.langid;
}

STDMETHODIMP CLangBarItemButton::GetTooltipString(BSTR* pbstrToolTip) {
  LANGID langid = get_language_id();
  if (langid == TEXTSERVICE_LANGID_HANS) {
    *pbstrToolTip = SysAllocString(L"左键切换模式，右键打开菜单");
  } else if (langid == TEXTSERVICE_LANGID_HANT) {
    *pbstrToolTip = SysAllocString(L"左鍵切換模式，右鍵打開菜單");
  } else {
    *pbstrToolTip = SysAllocString(
        L"Left-click to switch modes\n\nRight-click for more options");
  }

  return (*pbstrToolTip == NULL) ? E_OUTOFMEMORY : S_OK;
}

STDMETHODIMP CLangBarItemButton::OnClick(TfLBIClick click,
                                         POINT pt,
                                         const RECT* prcArea) {
  if (click == TF_LBI_CLK_LEFT) {
    _pTextService->_HandleLangBarMenuSelect(
        ascii_mode ? ID_WEASELTRAY_DISABLE_ASCII : ID_WEASELTRAY_ENABLE_ASCII);
    ascii_mode = !ascii_mode;
    if (_pLangBarItemSink) {
      _pLangBarItemSink->OnUpdate(TF_LBI_STATUS | TF_LBI_ICON);
    }
  } else if (click == TF_LBI_CLK_RIGHT && !_menu_open) {
    // The focused application's HWND may belong to another thread. Use
    // our private same-thread owner for all owner-draw menu messages.
    HWND owner = _theme_window;
    bool temporary_owner = false;
    if (!owner || !IsWindow(owner) ||
        GetWindowThreadProcessId(owner, nullptr) != GetCurrentThreadId()) {
      owner = CreateWindowExW(WS_EX_TOOLWINDOW, L"STATIC", L"", WS_POPUP,
                             0, 0, 0, 0, nullptr, nullptr, g_hInst, nullptr);
      temporary_owner = owner != nullptr;
    }
    if (!owner) return E_FAIL;
    HMENU menu = LoadLanguageBarMenu();
    if (!menu) {
      if (temporary_owner) DestroyWindow(owner);
      return E_FAIL;
    }
    AddRef();  // The menu pumps messages; keep this object alive.
    _menu_open = true;
    HMENU popup = GetSubMenu(menu, 0);
    if (weasel::MaintenanceOperationActive()) {
      EnableMenuItem(popup, ID_WEASELTRAY_DEPLOY, MF_BYCOMMAND | MF_GRAYED);
      EnableMenuItem(popup, ID_WEASELTRAY_SYNC, MF_BYCOMMAND | MF_GRAYED);
    }
    const UINT command = weasel::TrackWanxiangPopupMenu(
        popup, owner, pt, IsSystemDarkMode());
    DestroyMenu(menu);
    if (temporary_owner) DestroyWindow(owner);
    else PostMessageW(owner, WM_NULL, 0, 0);
    _menu_open = false;
    if (command) _pTextService->_HandleLangBarMenuSelect(command);
    Release();
  }
  return S_OK;
}

// Required COM methods, but a plain button does not advertise a shell menu.
STDMETHODIMP CLangBarItemButton::InitMenu(ITfMenu*) {
  return E_NOTIMPL;
}

STDMETHODIMP CLangBarItemButton::OnMenuSelect(UINT) {
  return E_NOTIMPL;
}

STDMETHODIMP CLangBarItemButton::GetIcon(HICON* phIcon) {
  if (!phIcon)
    return E_INVALIDARG;
  *phIcon = NULL;
  if (!_theme_window)
    _dark_taskbar = IsSystemDarkMode();
  const auto mode = weasel::SelectInputMode(ascii_mode, caps_lock);
  // Preserve explicit schema icons for Chinese/lowercase. Uppercase has its
  // own built-in icon so a custom ASCII icon cannot hide the lock state.
  const auto& custom = mode == weasel::InputMode::Chinese
                           ? _style.current_zhung_icon
                           : _style.current_ascii_icon;
  const int width = GetSystemMetrics(SM_CXSMICON);
  const int height = GetSystemMetrics(SM_CYSMICON);
  if (mode != weasel::InputMode::Uppercase && !custom.empty())
    *phIcon = (HICON)LoadImageW(NULL, custom.c_str(), IMAGE_ICON, width, height,
                               LR_LOADFROMFILE);
  if (!*phIcon)
    *phIcon = (HICON)LoadImageW(
        g_hInst,
        MAKEINTRESOURCEW(weasel::InputModeIconId(mode, _dark_taskbar)),
        IMAGE_ICON, width, height, LR_SHARED);
  return (*phIcon == NULL) ? E_FAIL : S_OK;
}

STDMETHODIMP CLangBarItemButton::GetText(BSTR* pbstrText) {
  *pbstrText = SysAllocString(L"Wanxiang Pinyin");
  return (*pbstrText == NULL) ? E_OUTOFMEMORY : S_OK;
}

STDMETHODIMP CLangBarItemButton::AdviseSink(REFIID riid,
                                            IUnknown* punk,
                                            DWORD* pdwCookie) {
  if (!IsEqualIID(riid, IID_ITfLangBarItemSink))
    return CONNECT_E_CANNOTCONNECT;
  if (_pLangBarItemSink != NULL)
    return CONNECT_E_ADVISELIMIT;

  if (punk->QueryInterface(IID_ITfLangBarItemSink,
                           (LPVOID*)&_pLangBarItemSink) != S_OK) {
    _pLangBarItemSink = NULL;
    return E_NOINTERFACE;
  }
  *pdwCookie = LANGBARITEMSINK_COOKIE;
  return S_OK;
}

STDMETHODIMP CLangBarItemButton::UnadviseSink(DWORD dwCookie) {
  if (dwCookie != LANGBARITEMSINK_COOKIE || _pLangBarItemSink == NULL)
    return CONNECT_E_NOCONNECTION;
  _pLangBarItemSink = NULL;
  return S_OK;
}

void CLangBarItemButton::RefreshCapsLock() {
  const bool locked = (::GetKeyState(VK_CAPITAL) & 1) != 0;
  const bool dark = IsSystemDarkMode();
  const bool changed = (ascii_mode && locked != caps_lock) ||
                       dark != _dark_taskbar;
  caps_lock = locked;
  _dark_taskbar = dark;
  if (changed && _pLangBarItemSink)
    _pLangBarItemSink->OnUpdate(TF_LBI_ICON);
}

void CLangBarItemButton::UpdateWeaselStatus(weasel::Status stat) {
  // Read the TSF client's own keyboard queue, not the server's queue.
  caps_lock = (::GetKeyState(VK_CAPITAL) & 1) != 0;
  if (stat.ascii_mode != ascii_mode) {
    ascii_mode = stat.ascii_mode;
  }
  if (_current_schema_zhung_icon != _style.current_zhung_icon) {
    _current_schema_zhung_icon = _style.current_zhung_icon;
  }
  if (_current_schema_ascii_icon != _style.current_ascii_icon) {
    _current_schema_ascii_icon = _style.current_ascii_icon;
  }
  if (_pLangBarItemSink) {
    _pLangBarItemSink->OnUpdate(TF_LBI_STATUS | TF_LBI_ICON);
  }
}

void CLangBarItemButton::SetLangbarStatus(DWORD dwStatus, BOOL fSet) {
  BOOL isChange = FALSE;

  if (fSet) {
    if (!(_status & dwStatus)) {
      _status |= dwStatus;
      isChange = TRUE;
    }
  } else {
    if (_status & dwStatus) {
      _status &= ~dwStatus;
      isChange = TRUE;
    }
  }

  if (isChange && _pLangBarItemSink) {
    _pLangBarItemSink->OnUpdate(TF_LBI_STATUS | TF_LBI_ICON);
  }

  return;
}

std::wstring WeaselTSF::_GetRootDir() {
  std::wstring dir{};
  ReadWanxiangRoot(dir);
  return dir;
}

void WeaselTSF::_HandleLangBarMenuSelect(UINT wID) {
  std::wstring dir{};
  switch (wID) {
    case ID_WEASELTRAY_DEPLOY:
    case ID_WEASELTRAY_SYNC:
      // The existing named pipe supports restricted TSF hosts; window
      // messages across integrity levels can be blocked by UIPI.
      if (!weasel::MaintenanceOperationActive() && !PostMaintenanceMenu(wID))
        MessageBoxW(nullptr, L"无法发起维护请求。", L"万象拼音", MB_OK | MB_ICONWARNING);
      break;
    case ID_WEASELTRAY_RERUN_SERVICE:
    case ID_WEASELTRAY_INSTALLDIR:
      if (ReadWanxiangRoot(dir) == ERROR_SUCCESS) {
        if (wID == ID_WEASELTRAY_RERUN_SERVICE) {
          if (!weasel::MaintenanceOperationActive() &&
              !weasel::LaunchInstalledCommand(dir, L"WanxiangServer.exe", L"/restart"))
            MessageBoxW(nullptr, L"无法启动输入服务，请检查安装路径。",
                        L"万象拼音", MB_OK | MB_ICONWARNING);
        } else
          open(dir);
      }
      break;
    case ID_WEASELTRAY_USERCONFIG:
      if (FAILED(RegGetStringValue(HKEY_CURRENT_USER, L"Software\\Wanxiang\\IME",
                                   L"UserDataDir", dir)) ||
          dir.empty()) {
        dir = WanxiangDefaultUserDataPath().wstring();
      }
      if (!dir.empty() && fs::exists(dir))
        open(dir);
      else
        MessageBoxW(NULL, (L"Not found: " + dir).c_str(), L"UserDataDir",
                    MB_ICONERROR | MB_OK);
      break;
    case ID_WEASELTRAY_LOGDIR:
      open(WeaselLogPath().wstring());
      break;
    case ID_WEASELTRAY_SETTINGS:
    case ID_WEASELTRAY_DICT_MANAGEMENT:
      // Settings is a local GUI command, available even before Rime is ready.
      if (ReadWanxiangRoot(dir) != ERROR_SUCCESS ||
          !weasel::LaunchInstalledCommand(dir, L"WanxiangDeployer.exe",
              wID == ID_WEASELTRAY_DICT_MANAGEMENT ? L"/dict" : L""))
        MessageBoxW(nullptr, L"无法打开输入法设置，请检查安装路径。",
                    L"万象拼音", MB_OK | MB_ICONWARNING);
      break;
    case ID_WEASELTRAY_CHECKUPDATE:
      open(L"https://github.com/amzxyz/wanxiang-ime/releases");
      break;
    case ID_WEASELTRAY_HOMEPAGE:
    case ID_WEASELTRAY_WIKI:
      open(L"https://github.com/amzxyz/wanxiang-ime");
      break;
    case ID_WEASELTRAY_FORUM:
      open(L"https://github.com/amzxyz/wanxiang-ime/discussions");
      break;
    default:
      m_client.TrayCommand(wID);
      break;
  }
}

HWND WeaselTSF::_GetFocusedContextWindow() {
  HWND hwnd = NULL;
  ITfDocumentMgr* pDocMgr;
  if (_pThreadMgr->GetFocus(&pDocMgr) == S_OK && pDocMgr != NULL) {
    ITfContext* pContext;
    if (pDocMgr->GetTop(&pContext) == S_OK && pContext != NULL) {
      ITfContextView* pContextView;
      if (pContext->GetActiveView(&pContextView) == S_OK &&
          pContextView != NULL) {
        pContextView->GetWnd(&hwnd);
        pContextView->Release();
      }
      pContext->Release();
    }
    pDocMgr->Release();
  }

  if (hwnd == NULL) {
    HWND hwndForeground = GetForegroundWindow();
    if (GetWindowThreadProcessId(hwndForeground, NULL) == GetCurrentThreadId())
      hwnd = hwndForeground;
  }

  return hwnd;
}

BOOL WeaselTSF::_InitLanguageBar() {
  com_ptr<ITfLangBarItemMgr> pLangBarItemMgr;
  BOOL fRet = FALSE;

  if (_pThreadMgr->QueryInterface(&pLangBarItemMgr) != S_OK)
    return FALSE;

  if ((_pLangBarButton = new CLangBarItemButton(this, GUID_LBI_INPUTMODE,
                                                _cand->style())) == NULL)
    return FALSE;

  if (pLangBarItemMgr->AddItem(_pLangBarButton) != S_OK) {
    _pLangBarButton = NULL;
    return FALSE;
  }

  _pLangBarButton->Show(TRUE);
  fRet = TRUE;

  return fRet;
}

void WeaselTSF::_UninitLanguageBar() {
  com_ptr<ITfLangBarItemMgr> pLangBarItemMgr;

  if (_pLangBarButton == NULL)
    return;

  if (_pThreadMgr->QueryInterface(&pLangBarItemMgr) == S_OK) {
    pLangBarItemMgr->RemoveItem(_pLangBarButton);
  }

  _pLangBarButton = NULL;
}

void WeaselTSF::_UpdateLanguageBar(weasel::Status stat) {
  if (!_pLangBarButton)
    return;
  DWORD flags;
  _GetCompartmentDWORD(flags, GUID_COMPARTMENT_KEYBOARD_INPUTMODE_CONVERSION);
  if (stat.ascii_mode)
    flags &= (~TF_CONVERSIONMODE_NATIVE);
  else
    flags |= TF_CONVERSIONMODE_NATIVE;
  if (stat.full_shape)
    flags |= TF_CONVERSIONMODE_FULLSHAPE;
  else
    flags &= (~TF_CONVERSIONMODE_FULLSHAPE);
  _SetCompartmentDWORD(flags, GUID_COMPARTMENT_KEYBOARD_INPUTMODE_CONVERSION);

  _pLangBarButton->UpdateWeaselStatus(stat);
}

void WeaselTSF::_ShowLanguageBar(BOOL show) {
  if (!_pLangBarButton)
    return;
  _pLangBarButton->Show(show);
}

void WeaselTSF::_EnableLanguageBar(BOOL enable) {
  if (!_pLangBarButton)
    return;
  _pLangBarButton->SetLangbarStatus(TF_LBI_STATUS_DISABLED, !enable);
}
