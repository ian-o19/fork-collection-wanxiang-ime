$ErrorActionPreference = 'Stop'
$tip = '0804:{CB0B825B-73F3-5BA8-8BDD-16542F398D0D}{CDBC08D6-F015-5BD5-8D83-641E58F01D3D}'
$old = '0804:{A3F4CDED-B1E9-41EE-9CA6-7B4D0DE6CB0A}{3D02CAB6-2B8E-4781-BA20-1C9267529467}'
$legacy = '0804:E0FE0804'
$pinyin = '0804:{81D4E9C9-1D3B-41BC-9E6C-4B40BF79E35E}{FA550B04-5AD7-411F-A5AC-CA038EC515D7}'
. (Join-Path $PSScriptRoot '../WeaselSetup/WeaselLanguageProfile.ps1') -Tip $tip -Library
function Assert-Equal($actual,$expected,[string]$message) {
    if ($actual -cne $expected) { throw "$message (actual: $actual, expected: $expected)" }
}
$items = [Collections.Generic.List[string]]::new()
foreach ($v in @($old,$legacy,$pinyin)) { $items.Add($v) }
$lang = @([pscustomobject]@{ LanguageTag = 'zh-CN'; InputMethodTips = $items })
Assert-Equal (Update-WeaselLanguageList $lang $tip) 1 'Install failed'
Assert-Equal ($items -join ',') "$old,$legacy,$pinyin,$tip" 'Install modified another input method'
Assert-Equal (Update-WeaselLanguageList $lang $tip) 0 'Reinstall was not idempotent'
Assert-Equal (Update-WeaselLanguageList $lang $tip -Remove) 1 'Uninstall failed'
Assert-Equal ($items -join ',') "$old,$legacy,$pinyin" 'Uninstall modified another input method'
Assert-Equal (Update-WeaselLanguageList $lang ($tip -replace '^0804:', '0404:')) 2 'Missing language must be reported'
Assert-Equal ($items -join ',') "$old,$legacy,$pinyin" 'Missing language modified another input method'
Write-Host 'Wanxiang profile isolation verified.'
