# Load the exact DLL in a process of the matching architecture, not a system Rime.
param(
    [Parameter(Mandatory=$true)][string]$Dll,
    [Parameter(Mandatory=$true)][ValidateSet(32,64)][int]$ExpectedBits
)
$ErrorActionPreference = 'Stop'
if ([IntPtr]::Size * 8 -ne $ExpectedBits) { throw "Wrong probe architecture" }
$Dll = (Resolve-Path -LiteralPath $Dll).Path
Add-Type -TypeDefinition @'
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;

public static class EvoModuleProbe {
    [DllImport("kernel32.dll", ExactSpelling=true, CharSet=CharSet.Unicode, SetLastError=true)]
    static extern IntPtr LoadLibraryExW(string file, IntPtr reserved, uint flags);
    [DllImport("kernel32.dll", ExactSpelling=true, CharSet=CharSet.Ansi, SetLastError=true)]
    static extern IntPtr GetProcAddress(IntPtr module, string name);
    [DllImport("kernel32.dll", ExactSpelling=true)]
    static extern bool FreeLibrary(IntPtr module);
    [UnmanagedFunctionPointer(CallingConvention.Cdecl)]
    delegate IntPtr GetApi();
    [UnmanagedFunctionPointer(CallingConvention.Cdecl)]
    delegate IntPtr FindModule([MarshalAs(UnmanagedType.LPStr)] string name);

    public static string Check(string path) {
        IntPtr lib = LoadLibraryExW(path, IntPtr.Zero, 0x8);
        if (lib == IntPtr.Zero) throw new Win32Exception(Marshal.GetLastWin32Error(), path);
        try {
            IntPtr api = GetProcAddress(lib, "rime_get_api");
            IntPtr find = GetProcAddress(lib, "RimeFindModule");
            if (api == IntPtr.Zero || find == IntPtr.Zero)
                throw new InvalidOperationException("Missing EVO C API exports");
            var get = (GetApi)Marshal.GetDelegateForFunctionPointer(api, typeof(GetApi));
            var module = (FindModule)Marshal.GetDelegateForFunctionPointer(find, typeof(FindModule));
            if (get() == IntPtr.Zero) throw new InvalidOperationException("Null Rime API");
            foreach (string name in new [] {"core", "dict", "gears", "levers", "lua", "octagram"}) {
                if (module(name) == IntPtr.Zero)
                    throw new InvalidOperationException("Missing registered module: " + name);
            }
            return "core, dict, gears, levers, lua, octagram; native predict: " +
                   (module("predict") != IntPtr.Zero ? "present" : "absent");
        } finally {
            FreeLibrary(lib);
        }
    }
}
'@
$result = [EvoModuleProbe]::Check($Dll)
Write-Host "$ExpectedBits-bit EVO loaded from $Dll"
Write-Host "Registered modules: $result"
