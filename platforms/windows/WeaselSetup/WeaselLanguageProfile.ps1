[CmdletBinding()]
param(
  [Parameter(Mandatory = $true)]
  [string]$Tip,

  [switch]$Uninstall,

  [switch]$Library
)

$ErrorActionPreference = 'Stop'

function Get-LanguageId([object]$Language) {
  try {
    return ([Globalization.CultureInfo]::GetCultureInfo(
        $Language.LanguageTag).LCID).ToString('X4')
  } catch {
    return $null
  }
}

# Return codes: 0 unchanged, 1 changed, 2 target language absent.
function Update-WeaselLanguageList(
  [System.Collections.IEnumerable]$LanguageList,
  [string]$ProfileTip,
  [switch]$Remove) {
  $changed = $false
  $profileLanguageId, $profileGuid = $ProfileTip -split ':', 2

  if (-not $Remove) {
    $target = @($LanguageList | Where-Object {
        (Get-LanguageId $_) -ieq $profileLanguageId
      }) | Select-Object -First 1
    if ($null -eq $target) {
      return 2
    }
  }

  foreach ($language in $LanguageList) {
    $remaining = @()
    foreach ($tip in $language.InputMethodTips) {
      $id = $tip.Substring($tip.IndexOf(':') + 1)
      if ($Remove -and $id -ieq $profileGuid) {
        continue
      }
      if ($id -ieq $profileGuid -and $remaining -icontains $tip) {
        continue
      }
      $remaining += $tip
    }
    if (($remaining -join ',') -cne ($language.InputMethodTips -join ',')) {
      $language.InputMethodTips.Clear()
      foreach ($tip in $remaining) {
        [void]$language.InputMethodTips.Add($tip)
      }
      $changed = $true
    }
  }

  if (-not $Remove -and $target.InputMethodTips -inotcontains $ProfileTip) {
    [void]$target.InputMethodTips.Add($ProfileTip)
    $changed = $true
  }
  return [int]$changed
}

if ($Library) {
  return
}

# Never migrate or delete an existing Weasel IMM/TSF layout.
if ($Tip -notmatch '^[0-9A-Fa-f]{4}:\{CB0B825B-73F3-5BA8-8BDD-16542F398D0D\}\{CDBC08D6-F015-5BD5-8D83-641E58F01D3D\}$') {
  throw 'Not a Wanxiang TSF profile'
}
$languageList = Get-WinUserLanguageList
$result = Update-WeaselLanguageList $languageList $Tip -Remove:$Uninstall
if ($result -eq 2) { exit 2 }
if ($result) { Set-WinUserLanguageList -LanguageList $languageList -Force }
# Clear only our own now-uninstalled default override.
if ($Uninstall) {
  $defaultTip = (Get-WinDefaultInputMethodOverride).InputMethodTip
  if ($defaultTip -and ($defaultTip -split ':', 2)[1] -ieq ($Tip -split ':', 2)[1]) {
    Set-WinDefaultInputMethodOverride
  }
}
exit 0
