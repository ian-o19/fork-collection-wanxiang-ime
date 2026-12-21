#include "RuntimeSettingsWire.h"

#include <cassert>

int main() {
  using namespace weasel;
  RuntimeSettingsRequest request{L"wanxiang", L"input_types",
                                 {L"\u81ea\u7136\u7801", L"a=b|c\nd"}};
  RuntimeSettingsRequest decoded;
  std::wstring wire;
  assert(EncodeRuntimeSettings(request, &wire));
  assert(DecodeRuntimeSettings(wire.data(), wire.size(), 2, &decoded));
  assert(decoded.schema == request.schema && decoded.group == request.group);
  assert(decoded.values == request.values);
  assert(!DecodeRuntimeSettings(wire.data(), wire.size() - 1, 2, &decoded));
  assert(!DecodeRuntimeSettings(wire.data(), wire.size(), 1, &decoded));
  assert(!DecodeRuntimeSettings(wire.data(), wire.size(), 3, &decoded));
  assert(!DecodeRuntimeSettings(nullptr, wire.size(), 2, &decoded));
  assert(!DecodeRuntimeSettings(wire.data(), wire.size(), 1025, &decoded));
  assert(!DecodeRuntimeSettings(wire.data(), kMaxSettingsWireChars + 1, 2, &decoded));
  request.values.clear();
  assert(EncodeRuntimeSettings(request, &wire));
  assert(DecodeRuntimeSettings(wire.data(), wire.size(), 0, &decoded));
  assert(decoded.values.empty());
  request.values = {std::wstring(L"a\0b", 3)};
  assert(!EncodeRuntimeSettings(request, &wire));
  request.values = {std::wstring(kMaxSettingsWireChars, L'x')};
  assert(!EncodeRuntimeSettings(request, &wire));
  request.values.assign(kMaxSettingsWireValues + 1, L"x");
  assert(!EncodeRuntimeSettings(request, &wire));
  request.values.clear();
  request.schema.clear();
  assert(!EncodeRuntimeSettings(request, &wire));
  return 0;
}
