@echo off
setlocal
cd /d "%~dp0"
if not exist env.bat copy env.vs2022.bat env.bat >nul
call env.bat
if not defined WEASEL_ROOT set "WEASEL_ROOT=%CD%"
if not defined BOOST_ROOT exit /b 1
if not exist "%BOOST_ROOT%\boost" (
  echo ERROR: Boost not found.
  exit /b 1
)
rem The repository-wide release version is authoritative for local and CI builds.
if not exist "%~dp0..\..\version.txt" exit /b 1
set "VERSION_MAJOR="
set "VERSION_MINOR="
set "VERSION_PATCH="
for /f "usebackq tokens=1-3 delims=." %%a in ("%~dp0..\..\version.txt") do (
  set "VERSION_MAJOR=%%a"
  set "VERSION_MINOR=%%b"
  set "VERSION_PATCH=%%c"
)
if not defined VERSION_MAJOR exit /b 1
if not defined VERSION_MINOR exit /b 1
if not defined VERSION_PATCH exit /b 1
set "WEASEL_VERSION=%VERSION_MAJOR%.%VERSION_MINOR%.%VERSION_PATCH%"
set "WEASEL_BUILD=0"
set "PRODUCT_VERSION=%WEASEL_VERSION%"
set "FILE_VERSION=%WEASEL_VERSION%.0"
if not defined BJAM_TOOLSET set BJAM_TOOLSET=msvc-14.3
if not defined PLATFORM_TOOLSET set PLATFORM_TOOLSET=v143
if defined DEVTOOLS_PATH set PATH=%DEVTOOLS_PATH%%PATH%
set build_config=Release
set build_option=/t:Build
set boost_build_variant=release
set build_boost=0
set build_weasel=0
set build_installer=0
set build_arm64=0
:parse_cmdline_options
if "%~1"=="" goto end_parsing_cmdline_options
if /i "%~1"=="boost" (set build_boost=1&goto next)
if /i "%~1"=="weasel" (set build_weasel=1&goto next)
if /i "%~1"=="installer" (set build_installer=1&set build_weasel=1&goto next)
if /i "%~1"=="release" (set build_config=Release&goto next)
if /i "%~1"=="debug" (set build_config=Debug&set boost_build_variant=debug&goto next)
if /i "%~1"=="rebuild" (set build_option=/t:Rebuild&goto next)
echo ERROR: unsupported option %~1. Use boost, weasel, installer, release, debug, or rebuild.
exit /b 1
:next
shift
goto parse_cmdline_options
:end_parsing_cmdline_options
if %build_boost%==0 if %build_weasel%==0 set build_weasel=1
if %build_boost%==1 (
  call :build_boost
  if errorlevel 1 goto error
  cd /d "%WEASEL_ROOT%"
)
if %build_weasel%==0 goto end
if not "%WANXIANG_EVO_SDK%"=="1" (
  echo ERROR: Prepare the verified EVO SDK first.
  exit /b 1
)
if not exist include\rime_api.h exit /b 1
if not exist include\rime_levers_api.h exit /b 1
if not exist lib64\rime.lib exit /b 1
if not exist lib\rime.lib exit /b 1
if not exist output\rime.dll exit /b 1
if not exist output\Win32\rime.dll exit /b 1
if not exist output\data\wanxiang.schema.yaml exit /b 1
if not exist output\data\dicts\jichu.dict.yaml exit /b 1
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools\prepare-resource-yaml.ps1 -Configuration %build_config%
if errorlevel 1 goto error
set WEASEL_PROJECT_PROPERTIES=BOOST_ROOT^
  PLATFORM_TOOLSET^
  VERSION_MAJOR^
  VERSION_MINOR^
  VERSION_PATCH^
  PRODUCT_VERSION^
  FILE_VERSION
cscript.exe //nologo render.js weasel.props %WEASEL_PROJECT_PROPERTIES%
if errorlevel 1 goto error
if defined SDKVER (set build_sdk_option=/p:WindowsTargetPlatformVersion=%SDKVER%) else (set build_sdk_option=)
msbuild.exe weasel.sln %build_option% /p:Configuration=%build_config% /p:Platform="x64" /fl2 %build_sdk_option%
if errorlevel 1 goto error
msbuild.exe weasel.sln %build_option% /p:Configuration=%build_config% /p:Platform="Win32" /fl1 %build_sdk_option%
if errorlevel 1 goto error
if %build_installer%==1 (
  copy /Y LICENSE.txt output\LICENSE.txt >nul
  if errorlevel 1 goto error
  "%ProgramFiles(x86)%\NSIS\Bin\makensis.exe" /DWEASEL_VERSION=%WEASEL_VERSION% /DWEASEL_BUILD=%WEASEL_BUILD% /DPRODUCT_VERSION=%PRODUCT_VERSION% output\install.nsi
  if errorlevel 1 goto error
)
goto end

:build_boost
  set BJAM_OPTIONS_COMMON=-j%NUMBER_OF_PROCESSORS%^
    --with-filesystem^
    --with-json^
    --with-locale^
    --with-regex^
    --with-serialization^
    --with-system^
    --with-thread^
    define=BOOST_USE_WINAPI_VERSION=0x0603^
    toolset=%BJAM_TOOLSET%^
    link=static^
    runtime-link=static^
    --build-type=complete
  
  set BJAM_OPTIONS_X86=%BJAM_OPTIONS_COMMON%^
    architecture=x86^
    address-model=32
  
  set BJAM_OPTIONS_X64=%BJAM_OPTIONS_COMMON%^
    architecture=x86^
    address-model=64
  
  set BJAM_OPTIONS_ARM32=%BJAM_OPTIONS_COMMON%^
    define=BOOST_USE_WINAPI_VERSION=0x0A00^
    architecture=arm^
    address-model=32
  
  set BJAM_OPTIONS_ARM64=%BJAM_OPTIONS_COMMON%^
    define=BOOST_USE_WINAPI_VERSION=0x0A00^
    architecture=arm^
    address-model=64
  
  cd /d %BOOST_ROOT%
  if not exist b2.exe call bootstrap.bat
  if errorlevel 1 goto error
  b2 %BJAM_OPTIONS_X86% stage %BOOST_COMPILED_LIBS%
  if errorlevel 1 goto error
  b2 %BJAM_OPTIONS_X64% stage %BOOST_COMPILED_LIBS%
  if errorlevel 1 goto error
  
  if %build_arm64% == 1 (
    b2 %BJAM_OPTIONS_ARM32% stage %BOOST_COMPILED_LIBS%
    if errorlevel 1 goto error
    b2 %BJAM_OPTIONS_ARM64% stage %BOOST_COMPILED_LIBS%
    if errorlevel 1 goto error
  )
  exit /b

:error
echo Windows build failed.
exit /b 1
:end
exit /b 0
