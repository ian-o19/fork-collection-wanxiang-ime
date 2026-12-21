# Configure the same native x64 MSVC environment for both Windows build targets.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$SdkVersion
)

$ErrorActionPreference = 'Stop'
if ($SdkVersion -notmatch '^\d+\.\d+\.\d+\.\d+$') { throw 'Invalid Windows SDK version' }
if (-not $env:GITHUB_ENV) { throw 'GITHUB_ENV is required' }

$vswhere = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio\Installer\vswhere.exe'
if (-not (Test-Path -LiteralPath $vswhere -PathType Leaf)) { throw 'vswhere.exe not found' }
$installation = (& $vswhere -latest -products '*' -version '[17.0,18.0)' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 Microsoft.Component.MSBuild -property installationPath | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or -not $installation) { throw 'Visual Studio 2022 C++ build tools not found' }
$vcvars = Join-Path $installation 'VC\Auxiliary\Build\vcvarsall.bat'
if (-not (Test-Path -LiteralPath $vcvars -PathType Leaf)) { throw 'vcvarsall.bat not found' }

# Import only the changes made by the native compiler setup. Use cmd /u to
# preserve Unicode paths; the command runs in a child process, not a new CI step.
$original = @{}
Get-ChildItem Env: | ForEach-Object { $original[$_.Name] = $_.Value }
$start = [System.Diagnostics.ProcessStartInfo]::new()
$start.FileName = $env:ComSpec
$start.Arguments = '/d /u /s /c "call "%WANXIANG_VCVARSALL%" x64 %WANXIANG_VC_SDK% >nul && set"'
$start.UseShellExecute = $false
$start.RedirectStandardOutput = $true
$start.StandardOutputEncoding = [System.Text.Encoding]::Unicode
$start.Environment['WANXIANG_VCVARSALL'] = $vcvars
$start.Environment['WANXIANG_VC_SDK'] = $SdkVersion
$process = [System.Diagnostics.Process]::Start($start)
try {
    $output = $process.StandardOutput.ReadToEnd()
    $process.WaitForExit()
    if ($process.ExitCode -ne 0) { throw "vcvarsall failed: $($process.ExitCode)" }
} finally {
    $process.Dispose()
}

$exports = @(
    foreach ($line in ($output -split '\r?\n')) {
        if ($line -notmatch '^([^=]+)=(.*)$') { continue }
        $name = $Matches[1]
        $value = $Matches[2]
        if ($name -match '^(GITHUB_|RUNNER_|ACTIONS_|WANXIANG_VCVARSALL$|WANXIANG_VC_SDK$|NODE_OPTIONS$)') { continue }
        if ($original.ContainsKey($name) -and $original[$name] -ceq $value) { continue }
        if ($name -ieq 'Path') { $name = 'PATH' }
        [System.Environment]::SetEnvironmentVariable($name, $value, 'Process')
        "$name=$value"
    }
)
if (-not $env:WindowsSDKVersion -or $env:WindowsSDKVersion.TrimEnd('\') -ne $SdkVersion) {
    throw "Expected Windows SDK $SdkVersion, got $env:WindowsSDKVersion"
}
if ($env:VSCMD_ARG_TGT_ARCH -ne 'x64') { throw 'Expected an x64 MSVC environment' }
foreach ($tool in @('cl.exe', 'msbuild.exe', 'dumpbin.exe')) {
    $command = Get-Command $tool -CommandType Application -ErrorAction Stop | Select-Object -First 1
    if (-not $command.Source.StartsWith("$installation\", [StringComparison]::OrdinalIgnoreCase)) {
        throw "Unexpected $tool location: $($command.Source)"
    }
    Write-Host "$tool = $($command.Source)"
}
Add-Content -LiteralPath $env:GITHUB_ENV -Value $exports -Encoding utf8NoBOM
Write-Host "MSVC x64 initialized; Windows SDK $SdkVersion"
