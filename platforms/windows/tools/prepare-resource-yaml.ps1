# Use exactly the same yaml-cpp revision as the locked EVO SDK. The library
# is linked statically into the settings process, never shipped as a DLL.
param([ValidateSet('Debug','Release')][string]$Configuration = 'Release')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$revision = '56e3bb550c91fd7005566f19c079cb7a503223cf'
$dep = Join-Path $root 'deps/resource-yaml'
$src = Join-Path $dep 'source'
New-Item -ItemType Directory -Force -Path $dep | Out-Null
function Run([string]$exe, [string[]]$arguments) {
    & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed: $($arguments -join ' ')" }
}
$newSource = -not (Test-Path -LiteralPath (Join-Path $src '.git'))
if ($newSource) {
    Run git @('init', $src)
    Run git @('-C', $src, 'remote', 'add', 'origin', 'https://github.com/jbeder/yaml-cpp.git')
}
$current = if ($newSource) { '' } else { & git -C $src rev-parse --verify HEAD }
if ($newSource -or $LASTEXITCODE -ne 0 -or $current -ne $revision) {
    Run git @('-C', $src, 'fetch', '--depth', '1', 'origin', $revision)
    Run git @('-C', $src, 'checkout', '--detach', $revision)
}
$current = & git -C $src rev-parse HEAD
if ($LASTEXITCODE -ne 0 -or $current -ne $revision) { throw 'Wrong yaml-cpp revision' }
if (& git -C $src status --porcelain --untracked-files=no) { throw 'Modified yaml-cpp dependency' }
foreach ($arch in @('x64','Win32')) {
    $out = Join-Path $dep "$arch/$Configuration"
    $lib = Join-Path $out 'lib/yaml-cpp.lib'
    $stamp = Join-Path $out 'revision.txt'
    if ((Test-Path $lib) -and (Test-Path $stamp) -and (Get-Content $stamp -Raw).Trim() -eq $revision) { continue }
    $build = Join-Path $dep "build/$arch/$Configuration"
    $runtime = if ($Configuration -eq 'Debug') { 'MultiThreadedDebug' } else { 'MultiThreaded' }
    Run cmake @('-S',$src,'-B',$build,'-G','Visual Studio 17 2022','-A',$arch,
        '-DYAML_BUILD_SHARED_LIBS=OFF','-DYAML_MSVC_SHARED_RT=OFF','-DYAML_CPP_BUILD_TESTS=OFF',
        '-DYAML_CPP_BUILD_TOOLS=OFF','-DYAML_CPP_BUILD_CONTRIB=OFF','-DYAML_CPP_FORMAT_SOURCE=OFF',
        '-DYAML_CPP_INSTALL=ON','-DCMAKE_DEBUG_POSTFIX=','-DCMAKE_INSTALL_LIBDIR=lib',
        "-DCMAKE_MSVC_RUNTIME_LIBRARY=$runtime")
    Run cmake @('--build',$build,'--config',$Configuration,'--target','yaml-cpp','--parallel','4')
    Run cmake @('--install',$build,'--config',$Configuration,'--prefix',$out)
    if (-not (Test-Path $lib)) { throw "Missing static YAML library: $lib" }
    Set-Content -LiteralPath $stamp -Value $revision -Encoding ascii
}
New-Item -ItemType Directory -Force -Path (Join-Path $dep 'include') | Out-Null
Copy-Item -LiteralPath (Join-Path $src 'include/yaml-cpp') -Destination (Join-Path $dep 'include') -Recurse -Force
$licenses = Join-Path $root 'output/licenses'
New-Item -ItemType Directory -Force -Path $licenses | Out-Null
Copy-Item -LiteralPath (Join-Path $src 'LICENSE') -Destination (Join-Path $licenses 'yaml-cpp-LICENSE.txt') -Force
