// WeaselServer.cpp : main source file for WanxiangServer.exe
//
//	WTL MessageLoop 封装了消息循环. 实现了 getmessage/dispatchmessage....

#include "stdafx.h"
#include "resource.h"
#include "WeaselService.h"
#include <WeaselIPC.h>
#include <WanxiangMaintenance.h>
#include <WanxiangServiceControl.h>
#include <WeaselUI.h>
#include <RimeWithWeasel.h>
#include <WeaselUtility.h>
#include <functional>
#include <ShellScalingApi.h>
#include <WinUser.h>
#include <memory>
#include <atlstr.h>
#pragma comment(lib, "Shcore.lib")
CAppModule _Module;

int WINAPI _tWinMain(HINSTANCE hInstance,
                     HINSTANCE /*hPrevInstance*/,
                     LPTSTR lpstrCmdLine,
                     int nCmdShow) {
  LoadWeaselLogLevelFromRegistry();
  LANGID langId = get_language_id();
  SetThreadUILanguage(langId);
  SetThreadLocale(langId);

  // Shcore is already a required runtime dependency. Do not reject a
  // working Windows installation based on a compatibility-mode version
  // query (or a failed RtlGetVersion call). DPI support is a capability.
  using SetDpiContext = BOOL (WINAPI*)(HANDLE);
  const auto set_dpi_context = reinterpret_cast<SetDpiContext>(
      GetProcAddress(GetModuleHandleW(L"user32.dll"), "SetProcessDpiAwarenessContext"));
  if (!set_dpi_context ||
      !set_dpi_context(reinterpret_cast<HANDLE>(static_cast<INT_PTR>(-4))))
    SetProcessDpiAwareness(PROCESS_PER_MONITOR_DPI_AWARE);

  // 防止服务进程开启输入法
  ImmDisableIME(-1);

  WCHAR user_name[20] = {0};
  DWORD size = _countof(user_name);
  GetUserName(user_name, &size);
  if (!_wcsicmp(user_name, L"SYSTEM")) {
    return 1;
  }

  HRESULT hRes = ::CoInitialize(NULL);
  // If you are running on NT 4.0 or higher you can use the following call
  // instead to make the EXE free threaded. This means that calls come in on a
  // random RPC thread.
  // HRESULT hRes = ::CoInitializeEx(NULL, COINIT_MULTITHREADED);
  ATLASSERT(SUCCEEDED(hRes));

  // this resolves ATL window thunking problem when Microsoft Layer for Unicode
  // (MSLU) is used
  ::DefWindowProc(NULL, 0, 0, 0L);

  AtlInitCommonControls(
      ICC_BAR_CLASSES);  // add flags to support other controls

  hRes = _Module.Init(NULL, hInstance);
  ATLASSERT(SUCCEEDED(hRes));

  if (!wcscmp(L"/userdir", lpstrCmdLine)) {
    CreateDirectory(WeaselUserDataPath().c_str(), NULL);
    WeaselServerApp::explore(WeaselUserDataPath());
    return 0;
  }
  if (!wcscmp(L"/weaseldir", lpstrCmdLine)) {
    WeaselServerApp::explore(WeaselServerApp::install_dir());
    return 0;
  }
  if (!wcscmp(L"/ascii", lpstrCmdLine) || !wcscmp(L"/nascii", lpstrCmdLine)) {
    weasel::Client client;
    bool ascii = !wcscmp(L"/ascii", lpstrCmdLine);
    if (client.Connect())  // try to connect to running server
    {
      if (ascii)
        client.TrayCommand(ID_WEASELTRAY_ENABLE_ASCII);
      else
        client.TrayCommand(ID_WEASELTRAY_DISABLE_ASCII);
    }
    return 0;
  }

  // A start-only request must never restart an already running service.
  const bool quit = !wcscmp(L"/q", lpstrCmdLine) || !wcscmp(L"/quit", lpstrCmdLine);
  const bool start_only = !*lpstrCmdLine || !wcscmp(L"/start", lpstrCmdLine);
  const HWND existing = FindWindowW(WEASEL_IPC_WINDOW, nullptr);
  if (existing && start_only) return 0;
  if (weasel::MaintenanceOperationActive()) {
    LOG(WARNING) << "Server start/stop deferred during maintenance.";
    return 1;
  }
  if (existing) {
    DWORD pid = 0;
    GetWindowThreadProcessId(existing, &pid);
    HANDLE process = pid ? OpenProcess(SYNCHRONIZE | PROCESS_QUERY_LIMITED_INFORMATION,
                                       FALSE, pid) : nullptr;
    bool same_installation = false;
    if (process) {
      std::wstring image(32768, L'\0');
      DWORD size = static_cast<DWORD>(image.size());
      if (QueryFullProcessImageNameW(process, 0, image.data(), &size)) {
        image.resize(size);
        std::error_code ec;
        same_installation = std::filesystem::equivalent(
            std::filesystem::path(image),
            WeaselServerApp::install_dir() / L"WanxiangServer.exe", ec) && !ec;
      }
    }
    bool stopped = false;
    if (same_installation) {
      // Wait on the actual old process, not Client::Connect's cached handle.
      // If startup has created its window but not the pipe yet, retry only
      // the missing-pipe case; never resend a possibly accepted request.
      weasel::ControlReply result = weasel::ControlReply::Missing;
      for (int attempt = 0; attempt < 50 && result == weasel::ControlReply::Missing;
           ++attempt) {
        if (WaitForSingleObject(process, 0) == WAIT_OBJECT_0) {
          stopped = true;
          break;
        }
        result = weasel::SendServiceControl(WEASEL_IPC_SHUTDOWN_SERVER, 0, pid);
        if (result == weasel::ControlReply::Missing) Sleep(100);
      }
      if (!stopped && result == weasel::ControlReply::Accepted)
        stopped = quit || WaitForSingleObject(process, 15000) == WAIT_OBJECT_0;
      // An acknowledgement may be lost while the old process exits.
      // /q is also used by the installer's bounded preflight.
      if (!stopped && result == weasel::ControlReply::Failed)
        stopped = WaitForSingleObject(process, quit ? 2000 : 15000) == WAIT_OBJECT_0;
      if (!stopped) stopped = WaitForSingleObject(process, 0) == WAIT_OBJECT_0;
    }
    if (process) CloseHandle(process);
    if (!stopped) {
      LOG(ERROR) << "Could not stop the previous Wanxiang input service.";
      if (!quit)
        MessageBoxW(nullptr, L"未能正常关闭旧输入服务，请确认维护任务已结束后重试。",
                    L"万象拼音", MB_OK | MB_ICONWARNING);
      return 1;
    }
  }
  if (quit) return 0;

  bool check_updates = !wcscmp(L"/update", lpstrCmdLine);
  if (check_updates) {
    WeaselServerApp::check_update();
  }

  CreateDirectory(WeaselUserDataPath().c_str(), NULL);

  int nRet = 0;
  try {
    LOG(INFO) << "constructing WeaselServerApp";
    WeaselServerApp app;
    RegisterApplicationRestart(NULL, 0);
    LOG(INFO) << "starting WeaselServerApp";
    nRet = app.Run();
    LOG(INFO) << "WeaselServerApp::Run returned: " << nRet;
  } catch (DWORD error) {
    LOG(ERROR) << "WeaselServer failed with Win32 error: " << error;
    nRet = -1;
  } catch (const std::exception& ex) {
    LOG(ERROR) << "WeaselServer failed with exception: " << ex.what();
    nRet = -1;
  } catch (...) {
    LOG(ERROR) << "WeaselServer failed with unknown exception";
    nRet = -1;
  }

  _Module.Term();
  ::CoUninitialize();

  return nRet;
}
