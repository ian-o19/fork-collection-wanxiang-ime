#include "InputModeIcon.h"

using weasel::CapsLockAfterKeyEvent;
using weasel::InputMode;
using weasel::InputModeIconId;
using weasel::SelectInputMode;

static_assert(SelectInputMode(false, false) == InputMode::Chinese);
static_assert(SelectInputMode(false, true) == InputMode::Chinese);
static_assert(SelectInputMode(true, false) == InputMode::Lowercase);
static_assert(SelectInputMode(true, true) == InputMode::Uppercase);
static_assert(InputModeIconId(InputMode::Chinese) == IDI_ZH);
static_assert(InputModeIconId(InputMode::Lowercase) == IDI_EN);
static_assert(InputModeIconId(InputMode::Uppercase) == IDI_EN_UPPER);
static_assert(InputModeIconId(InputMode::Chinese, false) == IDI_ZH);
static_assert(InputModeIconId(InputMode::Lowercase, false) == IDI_EN);
static_assert(InputModeIconId(InputMode::Uppercase, false) == IDI_EN_UPPER);
static_assert(InputModeIconId(InputMode::Chinese, true) == IDI_ZH_DARK);
static_assert(InputModeIconId(InputMode::Lowercase, true) == IDI_EN_DARK);
static_assert(InputModeIconId(InputMode::Uppercase, true) == IDI_EN_UPPER_DARK);
static_assert(CapsLockAfterKeyEvent(false, true, false));
static_assert(!CapsLockAfterKeyEvent(true, true, false));
static_assert(CapsLockAfterKeyEvent(true, true, true));
static_assert(!CapsLockAfterKeyEvent(false, true, true));
static_assert(CapsLockAfterKeyEvent(true, false, false));
static_assert(!CapsLockAfterKeyEvent(false, false, false));

int main() { return 0; }
