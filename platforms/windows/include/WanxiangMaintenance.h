#pragma once

#include <windows.h>
#include <cstdint>

namespace weasel {

// Keep the existing Rime ownership gate separate from the operation gate:
// the former must be released before the server reinitializes Rime; the
// latter spans preparation, compilation/sync, and that reinitialization.
inline constexpr wchar_t kMaintenanceOperationMutex[] = L"WanxiangMaintenanceOperationMutex";
inline constexpr wchar_t kRimeMaintenanceMutex[] = L"WanxiangDeployerMutex";
inline constexpr wchar_t kMaintenanceNoticeClass[] = L"WanxiangMaintenanceNotice";
inline constexpr UINT kMaintenanceNoticeMessage = WM_APP + 61;
// Progress and interactive completion notices share the same footprint.
inline constexpr int kMaintenanceNoticeWidthDip = 252;
inline constexpr int kMaintenanceNoticeHeightDip = 64;
// The startup launcher has not begun a deployment; admission can be retried.
inline constexpr int kStartupDeploymentDeferred = 2;

enum class MaintenanceKind : unsigned { None, Deploy, Sync };
enum class MaintenancePhase : unsigned { Preparing, Working, Frontend, Resuming, Success, Failure, Rejected, Partial };

inline bool ValidMaintenanceKind(MaintenanceKind kind) {
  return kind == MaintenanceKind::Deploy || kind == MaintenanceKind::Sync;
}
inline bool TerminalMaintenancePhase(MaintenancePhase phase) {
  return phase == MaintenancePhase::Success || phase == MaintenancePhase::Failure ||
         phase == MaintenancePhase::Rejected || phase == MaintenancePhase::Partial;
}
inline WPARAM EncodeMaintenanceNotice(MaintenanceKind kind, MaintenancePhase phase) {
  return MAKEWPARAM(static_cast<unsigned>(kind), static_cast<unsigned>(phase));
}
inline bool DecodeMaintenanceNotice(WPARAM value, MaintenanceKind& kind, MaintenancePhase& phase) {
  kind = static_cast<MaintenanceKind>(LOWORD(value));
  phase = static_cast<MaintenancePhase>(HIWORD(value));
  return ValidMaintenanceKind(kind) &&
         static_cast<unsigned>(phase) <= static_cast<unsigned>(MaintenancePhase::Partial);
}

class MaintenanceMutex {
 public:
  explicit MaintenanceMutex(const wchar_t* name) {
    handle_ = CreateMutexW(nullptr, TRUE, name);
    if (handle_ && GetLastError() == ERROR_ALREADY_EXISTS) {
      CloseHandle(handle_);
      handle_ = nullptr;
    }
  }
  ~MaintenanceMutex() { Release(); }
  MaintenanceMutex(const MaintenanceMutex&) = delete;
  MaintenanceMutex& operator=(const MaintenanceMutex&) = delete;
  explicit operator bool() const { return handle_ != nullptr; }
  void Release() {
    if (handle_) {
      ReleaseMutex(handle_);
      CloseHandle(handle_);
      handle_ = nullptr;
    }
  }
 private:
  HANDLE handle_ = nullptr;
};

inline bool MaintenanceMutexExists(const wchar_t* name) {
  HANDLE handle = OpenMutexW(SYNCHRONIZE, FALSE, name);
  if (!handle) return GetLastError() == ERROR_ACCESS_DENIED;
  CloseHandle(handle);
  return true;
}
inline bool MaintenanceOperationActive() {
  return MaintenanceMutexExists(kMaintenanceOperationMutex) ||
         MaintenanceMutexExists(kRimeMaintenanceMutex);
}

// Fire-and-forget, across processes. No pointer data, no synchronous Send,
// no shell balloon and no dependency on the current input session.
inline bool PostMaintenanceNotice(MaintenanceKind kind, MaintenancePhase phase) {
  if (!ValidMaintenanceKind(kind)) return false;
  const HWND window = FindWindowW(kMaintenanceNoticeClass, nullptr);
  return window && PostMessageW(window, kMaintenanceNoticeMessage,
                                EncodeMaintenanceNotice(kind, phase),
                                static_cast<LPARAM>(GetCurrentProcessId()));
}

}  // namespace weasel
