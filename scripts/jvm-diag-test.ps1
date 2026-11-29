# Child-process JVM diagnostic (one test per process, so a crash is contained
# and attributed to exactly one test). Called by windows-jvm-diagnostic-v2.yml.
# Modes:
#   load           - LoadLibrary(jvm.dll) only
#   ziptest        - LoadLibrary("zip.dll") by bare name, before/after SetDllDirectory
#   jni0           - JNI_CreateJavaVM, 0 options, no SetDllDirectory
#   jni0-bindir    - SetDllDirectory(runtime\bin), then JNI_CreateJavaVM, 0 options
#   jni1           - JNI_CreateJavaVM, 1 option (desktop jar classpath), no SetDllDirectory
#   jnifull        - JNI_CreateJavaVM, full cfg options, version 1.8, no SetDllDirectory
#   jnifull-bindir - SetDllDirectory(runtime\bin), then JNI_CreateJavaVM, full cfg opts, v1.8
#   jni17-bindir   - SetDllDirectory(runtime\bin), then JNI_CreateJavaVM, full cfg opts, v17
# Exit 0 = test completed (JNI rc is in the log); 2 = LoadLibrary failed.
# A crash exits with the Windows crash code (e.g. -1073740791 = 0xC0000409).
param(
  [string]$Mode = "load",
  [string]$JvmDll = "",
  [string]$InstallDir = "",
  [string]$CfgPath = "",
  [string]$BinDir = "",
  [string]$LogFile = ""
)
function Log([string]$s) { Write-Host $s; if ($LogFile) { Add-Content -Path $LogFile -Value $s -Encoding utf8 } }
"JVM diag child - mode=$Mode - $(Get-Date -Format o)" | Out-File -FilePath $LogFile -Encoding utf8
Set-Location $InstallDir
$diagCs = @"
using System;
using System.Runtime.InteropServices;
using System.Text;
public static class JvmDiag {
    [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    public static extern IntPtr LoadLibrary(string lpFileName);
    [DllImport("kernel32.dll", SetLastError = true)]
    public static extern bool FreeLibrary(IntPtr hModule);
    [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Ansi)]
    public static extern IntPtr GetProcAddress(IntPtr hModule, string lpProcName);
    [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    public static extern bool SetDllDirectory(string lpPathName);
    [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    public static extern uint FormatMessage(uint dwFlags, IntPtr lpSource, uint dwMessageId, uint dwLanguageId, StringBuilder lpBuffer, uint nSize, IntPtr Arguments);
    public static string ErrorText(uint code) {
        var sb = new StringBuilder(512);
        uint n = FormatMessage(0x00001000, IntPtr.Zero, code, 0, sb, (uint)sb.Capacity, IntPtr.Zero);
        return n == 0 ? "(no message)" : sb.ToString().Trim();
    }
    public static IntPtr LoadHandle(string path, out uint err) {
        IntPtr h = LoadLibrary(path);
        err = (h == IntPtr.Zero) ? (uint)Marshal.GetLastWin32Error() : 0;
        return h;
    }
    public static IntPtr GetCreateFn(IntPtr h, out uint err) {
        IntPtr fn = GetProcAddress(h, "JNI_CreateJavaVM");
        err = (fn == IntPtr.Zero) ? (uint)Marshal.GetLastWin32Error() : 0;
        return fn;
    }
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Ansi)]
    public struct JavaVMOption {
        public string optionString;
        public IntPtr extraInfo;
    }
    [StructLayout(LayoutKind.Sequential)]
    public struct JavaVMInitArgs {
        public int version;
        public int nOptions;
        public IntPtr options;
        public byte ignoreUnrecognized;
    }
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    public delegate int JNI_CreateJavaVMDelegate(out IntPtr pvm, out IntPtr penv, ref JavaVMInitArgs args);
    public static int CallJNI(IntPtr fnPtr, string[] opts, int version) {
        var del = (JNI_CreateJavaVMDelegate)Marshal.GetDelegateForFunctionPointer(fnPtr, typeof(JNI_CreateJavaVMDelegate));
        int n = opts.Length;
        int size = Marshal.SizeOf(typeof(JavaVMOption));
        IntPtr arr = Marshal.AllocHGlobal(size * n);
        try {
            for (int i = 0; i < n; i++) {
                var o = new JavaVMOption();
                o.optionString = opts[i];
                o.extraInfo = IntPtr.Zero;
                Marshal.StructureToPtr(o, IntPtr.Add(arr, size * i), false);
            }
            var args = new JavaVMInitArgs();
            args.version = version;
            args.nOptions = n;
            args.options = arr;
            args.ignoreUnrecognized = 1;
            IntPtr vm, env;
            return del(out vm, out env, ref args);
        } finally {
            for (int i = 0; i < n; i++) { try { Marshal.DestroyStructure(IntPtr.Add(arr, size * i), typeof(JavaVMOption)); } catch {} }
            Marshal.FreeHGlobal(arr);
        }
    }
}
"@
Add-Type -TypeDefinition $diagCs
Log "C# helper compiled OK"

if ($Mode -eq "ziptest") {
    $e0 = 0
    $hz = [JvmDiag]::LoadHandle("zip.dll", [ref]$e0)
    if ($hz -eq [IntPtr]::Zero) { Log "zip.dll bare LoadLibrary BEFORE SetDllDirectory: FAIL err=$e0 ($([JvmDiag]::ErrorText($e0)))" }
    else { Log "zip.dll bare LoadLibrary BEFORE SetDllDirectory: OK handle=0x$($hz.ToInt64().ToString('X'))" }
    $sd = [JvmDiag]::SetDllDirectory($BinDir)
    Log "SetDllDirectory($BinDir): $sd"
    $e1 = 0
    $hz2 = [JvmDiag]::LoadHandle("zip.dll", [ref]$e1)
    if ($hz2 -eq [IntPtr]::Zero) { Log "zip.dll bare LoadLibrary AFTER SetDllDirectory: FAIL err=$e1 ($([JvmDiag]::ErrorText($e1)))" }
    else { Log "zip.dll bare LoadLibrary AFTER SetDllDirectory: OK handle=0x$($hz2.ToInt64().ToString('X'))" }
    Log "ziptest complete"
    exit 0
}

# --- Parse the launcher .cfg ---
$cfgLines = Get-Content $CfgPath
$jars = @()
$javaOpts = @()
foreach ($line in $cfgLines) {
    if ($line -match '^app\.classpath=(.*)$') { $jars += $Matches[1] }
    elseif ($line -match '^java-options=(.*)$') { $javaOpts += $Matches[1] }
    elseif ($line -match '^(-D.*)$') { $javaOpts += $Matches[1] }
}
$cp = ($jars | ForEach-Object { $_ -replace '\$APPDIR', $InstallDir }) -join ';'
$fullOpts = @("-Djava.class.path=$cp") + ($javaOpts | ForEach-Object { $_ -replace '\$APPDIR', $InstallDir })
$desktopJar = $jars | Where-Object { $_ -match 'desktop-.*\.jar' } | Select-Object -First 1
$minOpts = @("-Djava.class.path=" + ($desktopJar -replace '\$APPDIR', $InstallDir))
Log "cfg: classpath entries=$($jars.Count), java-options=$($javaOpts.Count), total JVM options=$($fullOpts.Count)"

# --- Load jvm.dll ---
$err = 0
$h = [JvmDiag]::LoadHandle($JvmDll, [ref]$err)
if ($h -eq [IntPtr]::Zero) { Log "LoadLibrary(jvm.dll): FAIL err=$err ($([JvmDiag]::ErrorText($err)))"; exit 2 }
Log "LoadLibrary(jvm.dll): OK handle=0x$($h.ToInt64().ToString('X'))"
if ($Mode -eq "load") { Log "load complete"; exit 0 }

# --- Optional SetDllDirectory before JNI ---
if ($Mode -like "*-bindir") {
    $sd = [JvmDiag]::SetDllDirectory($BinDir)
    Log "SetDllDirectory($BinDir): $sd"
}

# --- JNI_CreateJavaVM ---
$gerr = 0
$fn = [JvmDiag]::GetCreateFn($h, [ref]$gerr)
if ($fn -eq [IntPtr]::Zero) { Log "GetProcAddress(JNI_CreateJavaVM): FAIL err=$gerr ($([JvmDiag]::ErrorText($gerr)))"; exit 2 }
Log "GetProcAddress(JNI_CreateJavaVM): OK"
$opts = @()
$ver = 0x00010008
switch ($Mode) {
    "jni0" { $opts = @(); $ver = 0x00010008 }
    "jni0-bindir" { $opts = @(); $ver = 0x00010008 }
    "jni1" { $opts = $minOpts; $ver = 0x00010008 }
    "jnifull" { $opts = $fullOpts; $ver = 0x00010008 }
    "jnifull-bindir" { $opts = $fullOpts; $ver = 0x00010008 }
    "jni17-bindir" { $opts = $fullOpts; $ver = 0x00110000 }
    default { Log "unknown mode: $Mode"; exit 2 }
}
Log "calling JNI_CreateJavaVM version=0x$($ver.ToString('X')) options=$($opts.Count)"
$rc = [JvmDiag]::CallJNI($fn, $opts, $ver)
Log "JNI_CreateJavaVM rc=$rc (0=OK, -1=JNI_ERR, -3=JNI_EVERSION, -4=JNI_ENOMEM, -6=JNI_EINVAL)"
Log "child complete mode=$Mode rc=$rc"
if ($rc -eq 0) { exit 0 } else { exit 100 }
