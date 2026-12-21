// Installer integration test only; not included in the product package.
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <shlobj.h>
#include <shobjidl.h>
#include <wrl/client.h>

#include <array>
#include <filesystem>
#include <iostream>
#include <string>
#include <system_error>

namespace {
using Microsoft::WRL::ComPtr;
namespace fs = std::filesystem;
using PathBuffer = std::array<wchar_t, 32768>;

std::string Utf8(const std::wstring& value) {
  if (value.empty()) return {};
  const int size = WideCharToMultiByte(CP_UTF8, 0, value.data(),
      static_cast<int>(value.size()), nullptr, 0, nullptr, nullptr);
  if (size <= 0) return "<UTF-8 conversion failed>";
  std::string result(static_cast<size_t>(size), '\0');
  WideCharToMultiByte(CP_UTF8, 0, value.data(), static_cast<int>(value.size()),
                     result.data(), size, nullptr, nullptr);
  return result;
}

int Failed(const char* operation, HRESULT hr) {
  std::cerr << operation << " failed: HRESULT=0x" << std::hex
            << static_cast<unsigned long>(hr) << std::dec << '\n';
  return 1;
}

bool SameExistingPath(const std::wstring& actual, const fs::path& expected,
                      bool directory) {
  if (actual.empty()) return false;
  PathBuffer expanded{};
  const DWORD count = ExpandEnvironmentStringsW(actual.c_str(), expanded.data(),
                                                static_cast<DWORD>(expanded.size()));
  if (!count || count > expanded.size()) return false;
  const fs::path path(expanded.data());
  std::error_code ec;
  const bool actual_type = directory ? fs::is_directory(path, ec)
                                     : fs::is_regular_file(path, ec);
  if (ec || !actual_type) return false;
  const bool expected_type = directory ? fs::is_directory(expected, ec)
                                       : fs::is_regular_file(expected, ec);
  if (ec || !expected_type) return false;
  return fs::equivalent(path, expected, ec) && !ec;
}

int Verify(const wchar_t* filename, const wchar_t* root) {
  const fs::path expected_root(root);
  const fs::path expected_target = expected_root / L"WanxiangDeployer.exe";
  std::cout << "Reading installed shortcut via IShellLinkW: "
            << Utf8(filename) << '\n';

  ComPtr<IShellLinkW> link;
  HRESULT hr = CoCreateInstance(CLSID_ShellLink, nullptr, CLSCTX_INPROC_SERVER,
                                IID_PPV_ARGS(link.GetAddressOf()));
  if (FAILED(hr)) return Failed("CoCreateInstance(CLSID_ShellLink)", hr);

  ComPtr<IPersistFile> persist;
  hr = link.As(&persist);
  if (FAILED(hr)) return Failed("QueryInterface(IPersistFile)", hr);

  // Open the existing .lnk explicitly. Unlike WScript.CreateShortcut, this
  // cannot silently return a new, empty shortcut object if loading fails.
  hr = persist->Load(filename, STGM_READ);
  if (FAILED(hr)) return Failed("IPersistFile::Load", hr);

  PathBuffer target{}, raw{}, working{}, arguments{};
  const HRESULT path_hr = link->GetPath(target.data(),
      static_cast<int>(target.size()), nullptr, 0);
  const HRESULT raw_hr = link->GetPath(raw.data(),
      static_cast<int>(raw.size()), nullptr, SLGP_RAWPATH);
  const HRESULT working_hr = link->GetWorkingDirectory(working.data(),
      static_cast<int>(working.size()));
  const HRESULT arguments_hr = link->GetArguments(arguments.data(),
      static_cast<int>(arguments.size()));

  int show = 0;
  const HRESULT show_hr = link->GetShowCmd(&show);
  std::cout << "Settings shortcut: target=[" << Utf8(target.data())
            << "]; rawTarget=[" << Utf8(raw.data())
            << "]; arguments=[" << Utf8(arguments.data())
            << "]; workingDirectory=[" << Utf8(working.data())
            << "]; expected=[" << Utf8(expected_target.wstring())
            << "]; show=" << show << '\n';
  if (FAILED(path_hr)) return Failed("IShellLinkW::GetPath", path_hr);
  if (FAILED(working_hr)) return Failed("IShellLinkW::GetWorkingDirectory", working_hr);
  if (FAILED(arguments_hr)) return Failed("IShellLinkW::GetArguments", arguments_hr);
  if (FAILED(show_hr)) return Failed("IShellLinkW::GetShowCmd", show_hr);

  if (!SameExistingPath(target.data(), expected_target, false)) {
    std::cerr << "Shortcut does not resolve to the installed settings executable.\n";
    return 2;
  }
  if (SUCCEEDED(raw_hr) && raw[0] &&
      !SameExistingPath(raw.data(), expected_target, false)) {
    std::cerr << "Raw shortcut target differs from the installed settings executable.\n";
    return 2;
  }
  if (!SameExistingPath(working.data(), expected_root, true)) {
    std::cerr << "Shortcut working directory does not match the installation root.\n";
    return 3;
  }
  if (arguments[0] || show != SW_SHOWNORMAL) {
    std::cerr << "Shortcut must open normal settings without arguments.\n";
    return 4;
  }
  std::cout << "Verified installed settings shortcut (target, working directory, "
               "arguments, and window mode).\n";
  return 0;
}
}  // namespace

int wmain(int argc, wchar_t* argv[]) {
  if (argc != 3) {
    std::cerr << "Usage: TestSettingsShortcut.exe <shortcut.lnk> <installation root>\n";
    return 1;
  }
  const HRESULT hr = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
  if (FAILED(hr)) return Failed("CoInitializeEx", hr);
  int result = 1;
  try {
    result = Verify(argv[1], argv[2]);
  } catch (const std::exception& error) {
    std::cerr << "Shortcut verification exception: " << error.what() << '\n';
  } catch (...) {
    std::cerr << "Unexpected shortcut verification exception.\n";
  }
  CoUninitialize();
  return result;
}
