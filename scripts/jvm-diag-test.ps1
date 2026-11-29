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
#   jnifull-findclass - JNI_CreateJavaVM, full cfg opts, v1.8, then FindClass(app.mainclass)
#     (tests the full path the launcher itself takes: VM creation + loading
#     the main class; exit 0 = FindClass OK, 100 = JNI error, 101 = FindClass failed)
#   jni0-nocd      - like jni0 but WITHOUT Set-Location (stays in the workspace
#     cwd, like the v2 run where Set-Location failed - v2.2 cwd control)
#   jni0-repeat    - identical to jni0, run a second time (v2.2 flakiness control)
#   jni0-runnerjdk - like jni0 but against the runner's own installed JDK
#     jvm.dll (v2.2 host control; parent sets JVM_DIAG_JVMDLL to it)
# Exit 0 = test completed (JNI rc is in the log); 2 = LoadLibrary failed.
# A crash exits with the Windows crash code (e.g. -1073740791 = 0xC0000409).
param(
  [string]$Mode = "",
  [string]$JvmDll = "",
  [string]$InstallDir = "",
  [string]$CfgPath = "",
  [string]$BinDir = "",
  [string]$LogFile = ""
)
# v2.1: paths arrive via environment variables, NOT the command line.
# (v2 run 46215870380: the pre-quoted argument string broke because
# InstallLocation ends with a trailing backslash, so `-InstallDir
# "C:\Program Files\...\" parses `\"` as an escaped quote and shifts
# every later parameter - LogFile empty, CfgPath garbage, 0 cfg entries.)
# Env vars are inherited by Start-Process children and need no quoting.
if (-not $Mode) { $Mode = $env:JVM_DIAG_MODE }
if (-not $JvmDll) { $JvmDll = $env:JVM_DIAG_JVMDLL }
if (-not $InstallDir) { $InstallDir = $env:JVM_DIAG_INSTALLDIR }
if (-not $CfgPath) { $CfgPath = $env:JVM_DIAG_CFG }
if (-not $BinDir) { $BinDir = $env:JVM_DIAG_BINDIR }
if (-not $LogFile) { $LogFile = $env:JVM_DIAG_LOGFILE }
if (-not $Mode) { $Mode = "load" }
if (-not $LogFile) { $LogFile = Join-Path $env:TEMP "child-$Mode.diag.log" }
function Log([string]$s) { Write-Host $s; if ($LogFile) { Add-Content -Path $LogFile -Value $s -Encoding utf8 } }
"JVM diag child - mode=$Mode - $(Get-Date -Format o)" | Out-File -FilePath $LogFile -Encoding utf8
# v2.1 fail-fast guards: a bad path must stop the child loudly instead of
# silently running with empty options (v2 run 46215870380 ran jnifull with
# a 1-option empty classpath because CfgPath was garbage).
if (-not $InstallDir -or -not (Test-Path $InstallDir)) { Log "ERROR: InstallDir not found: '$InstallDir'"; exit 2 }
if (-not $JvmDll -or -not (Test-Path $JvmDll)) { Log "ERROR: JvmDll not found: '$JvmDll'"; exit 2 }
if (-not $CfgPath -or -not (Test-Path $CfgPath)) { Log "ERROR: CfgPath not found: '$CfgPath'"; exit 2 }
if (($Mode -like "*-bindir" -or $Mode -eq "ziptest") -and (-not $BinDir -or -not (Test-Path $BinDir))) { Log "ERROR: BinDir not found: '$BinDir'"; exit 2 }
# v2.2: *-nocd modes skip Set-Location (cwd control - the v2 run's children
# stayed in the workspace cwd because Set-Location failed there, while v2.1
# children ran with cwd=install dir and every JNI call crashed).
if ($Mode -notlike "*-nocd") { Set-Location $InstallDir }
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
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    public delegate IntPtr FindClassDelegate(IntPtr env, string name);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    public delegate IntPtr ExceptionOccurredDelegate(IntPtr env);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    public delegate void ExceptionDescribeDelegate(IntPtr env);
    [UnmanagedFunctionPointer(CallingConvention.StdCall)]
    public delegate void ExceptionClearDelegate(IntPtr env);
    public static IntPtr GetEnvFn(IntPtr env, int index) {
        IntPtr table = Marshal.ReadIntPtr(env);
        return Marshal.ReadIntPtr(table, index * IntPtr.Size);
    }
    // Creates the VM with the given options, then FindClass(className).
    // JNI function-table indices (stable across JNI versions):
    // FindClass=6, ExceptionOccurred=15, ExceptionDescribe=16, ExceptionClear=17.
    // Returns 0 if FindClass succeeded, 100 if JNI_CreateJavaVM failed,
    // 101 if the VM was created but FindClass failed (details in findResult
    // and in the ExceptionDescribe output on stderr).
    public static int CallJNIAndFindClass(IntPtr fnPtr, string[] opts, int version, string className, out string findResult) {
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
            int rc = del(out vm, out env, ref args);
            if (rc != 0) { findResult = "JNI_CreateJavaVM rc=" + rc; return 100; }
            if (env == IntPtr.Zero) { findResult = "JNI_CreateJavaVM rc=0 but JNIEnv is null"; return 100; }
            IntPtr findFn = GetEnvFn(env, 6);
            var find = (FindClassDelegate)Marshal.GetDelegateForFunctionPointer(findFn, typeof(FindClassDelegate));
            IntPtr cls = find(env, className);
            if (cls == IntPtr.Zero) {
                IntPtr excFn = GetEnvFn(env, 15);
                var exc = (ExceptionOccurredDelegate)Marshal.GetDelegateForFunctionPointer(excFn, typeof(ExceptionOccurredDelegate));
                IntPtr thrown = exc(env);
                if (thrown != IntPtr.Zero) {
                    IntPtr descFn = GetEnvFn(env, 16);
                    var desc = (ExceptionDescribeDelegate)Marshal.GetDelegateForFunctionPointer(descFn, typeof(ExceptionDescribeDelegate));
                    desc(env);
                    IntPtr clrFn = GetEnvFn(env, 17);
                    var clr = (ExceptionClearDelegate)Marshal.GetDelegateForFunctionPointer(clrFn, typeof(ExceptionClearDelegate));
                    clr(env);
                    findResult = "FindClass FAILED for " + className + " (exception pending, see ExceptionDescribe output on stderr)";
                } else {
                    findResult = "FindClass FAILED for " + className + " (no exception pending)";
                }
                return 101;
            }
            findResult = "FindClass OK: " + className;
            return 0;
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
$mainClass = ""
foreach ($line in $cfgLines) {
    if ($line -match '^app\.classpath=(.*)$') { $jars += $Matches[1] }
    elseif ($line -match '^java-options=(.*)$') { $javaOpts += $Matches[1] }
    elseif ($line -match '^app\.mainclass=(.*)$') { $mainClass = $Matches[1].Trim() }
    elseif ($line -match '^(-D.*)$') { $javaOpts += $Matches[1] }
}
$cp = ($jars | ForEach-Object { $_ -replace '\$APPDIR', $InstallDir }) -join ';'
$fullOpts = @("-Djava.class.path=$cp") + ($javaOpts | ForEach-Object { $_ -replace '\$APPDIR', $InstallDir })
$desktopJar = $jars | Where-Object { $_ -match 'desktop-.*\.jar' } | Select-Object -First 1
$minOpts = @("-Djava.class.path=" + ($desktopJar -replace '\$APPDIR', $InstallDir))
Log "cfg: classpath entries=$($jars.Count), java-options=$($javaOpts.Count), total JVM options=$($fullOpts.Count)"
# v2.1: never run with an empty classpath - a 0-entry parse means the cfg
# path was wrong (run 46215870380 silently ran jnifull with 1 empty option).
if ($jars.Count -eq 0) { Log "ERROR: cfg parsed 0 classpath entries from $CfgPath - refusing to run with empty options"; exit 2 }
$mainClassJni = $mainClass -replace '\.', '/'
Log "cfg: mainclass=$mainClass (jni: $mainClassJni)"
if ($Mode -eq "jnifull-findclass" -and -not $mainClass) { Log "ERROR: app.mainclass not found in cfg"; exit 2 }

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
    "jnifull-findclass" { $opts = $fullOpts; $ver = 0x00010008 }
    "jni0-nocd" { $opts = @(); $ver = 0x00010008 }
    "jni0-repeat" { $opts = @(); $ver = 0x00010008 }
    "jni0-runnerjdk" { $opts = @(); $ver = 0x00010008 }
    default { Log "unknown mode: $Mode"; exit 2 }
}
Log "calling JNI_CreateJavaVM version=0x$($ver.ToString('X')) options=$($opts.Count)"
if ($Mode -eq "jnifull-findclass") {
    # CallJNIAndFindClass returns 0 (FindClass OK), 100 (JNI error),
    # 101 (VM ok, FindClass failed) - exit with the rc itself so the
    # parent Verdict can tell them apart.
    $findResult = ""
    $rc = [JvmDiag]::CallJNIAndFindClass($fn, $opts, $ver, $mainClassJni, [ref]$findResult)
    Log $findResult
    Log "child complete mode=$Mode rc=$rc"
    if ($rc -eq 0) { exit 0 } else { exit $rc }
}
$rc = [JvmDiag]::CallJNI($fn, $opts, $ver)
Log "JNI_CreateJavaVM rc=$rc (0=OK, -1=JNI_ERR, -3=JNI_EVERSION, -4=JNI_ENOMEM, -6=JNI_EINVAL)"
Log "child complete mode=$Mode rc=$rc"
if ($rc -eq 0) { exit 0 } else { exit 100 }
