#pragma once

#include <WeaselIPC.h>
#include <string>
#include <filesystem>

namespace weasel {

// A separate, bounded connection for UI commands. No Rime session ID,
// shared client state, or retry after the server may have received a command.
enum class ControlReply { Accepted, Missing, Failed };

inline ControlReply SendServiceControl(WEASEL_IPC_COMMAND command,
                                       DWORD parameter = 0,
                                       DWORD expected_pid = 0,
                                       DWORD* reply = nullptr) {
  const auto name = GetPipeName();
  HANDLE pipe = CreateFileW(name.c_str(), GENERIC_READ | GENERIC_WRITE,
      0, nullptr, OPEN_EXISTING, FILE_FLAG_OVERLAPPED, nullptr);
  if (pipe == INVALID_HANDLE_VALUE) {
    const DWORD error = GetLastError();
    return error == ERROR_FILE_NOT_FOUND || error == ERROR_PATH_NOT_FOUND
        ? ControlReply::Missing : ControlReply::Failed;
  }
  ULONG pid = 0;
  DWORD mode = PIPE_READMODE_MESSAGE;
  if ((expected_pid && (!GetNamedPipeServerProcessId(pipe, &pid) || pid != expected_pid)) ||
      !SetNamedPipeHandleState(pipe, &mode, nullptr, nullptr)) {
    CloseHandle(pipe);
    return ControlReply::Failed;
  }
  OVERLAPPED operation{};
  operation.hEvent = CreateEventW(nullptr, TRUE, FALSE, nullptr);
  if (!operation.hEvent) {
    CloseHandle(pipe);
    return ControlReply::Failed;
  }
  PipeMessage message{command, parameter, 0};
  DWORD result = 0, received = 0;
  BOOL ok = TransactNamedPipe(pipe, &message, sizeof(message),
      &result, sizeof(result), &received, &operation);
  if (ok) {
    ok = GetOverlappedResult(pipe, &operation, &received, FALSE);
  } else if (GetLastError() == ERROR_IO_PENDING) {
    if (WaitForSingleObject(operation.hEvent, 2000) == WAIT_OBJECT_0) {
      ok = GetOverlappedResult(pipe, &operation, &received, FALSE);
    } else {
      CancelIoEx(pipe, &operation);
      // The OVERLAPPED storage must remain alive until cancellation completes.
      GetOverlappedResult(pipe, &operation, &received, TRUE);
    }
  }
  CloseHandle(operation.hEvent);
  CloseHandle(pipe);
  if (!ok || received != sizeof(result)) return ControlReply::Failed;
  if (reply) *reply = result;
  return ControlReply::Accepted;
}

// Start only the explicitly named installed executable, without cmd.exe
// or a shell file association. The caller supplies the registered root.
inline bool LaunchInstalledCommand(const std::wstring& root,
                                   const wchar_t* executable,
                                   const wchar_t* argument) {
  if (root.empty() || !std::filesystem::path(root).is_absolute()) return false;
  const auto path = (std::filesystem::path(root) / executable).wstring();
  std::wstring command = L"\"" + path + L"\" " + argument;
  STARTUPINFOW startup{sizeof(startup)};
  PROCESS_INFORMATION info{};
  if (!CreateProcessW(path.c_str(), command.data(), nullptr, nullptr, FALSE,
                      CREATE_NO_WINDOW, nullptr, root.c_str(), &startup, &info))
    return false;
  CloseHandle(info.hThread);
  CloseHandle(info.hProcess);
  return true;
}
}  // namespace weasel
