// MONAZZEM Windows launcher (replaces the jpackage launcher).
//
// WHY: the jpackage launcher binary is defective - proven by elimination
// (diag v2.3-v2.7 + ZIP smoke tests, runs 46218853686 ... 46227318311):
// the app + jars + .cfg + bundled runtime (9 jlink modules incl.
// java.sql + java.net.http) ALL work - a plain JNI host (scripts/
// nativehost.c --call-main) and the runner JDK (full and --limit-modules
// to exactly the 9 bundled modules) both start the app and keep it
// alive, and the mixed-cfg test refutes the $APPDIR-in-java-options
// theory - yet the jpackage launcher still exits 1 with the same cfg
// and runtime. So this minimal launcher performs the same JNI steps
// the jpackage launcher should perform (LoadLibrary(jvm.dll) +
// JNI_CreateJavaVM + FindClass(main) + CallStaticVoidMethod(main)),
// reading the same .cfg the jpackage launcher reads.
//
// LAYOUT (same as the jpackage app image):
//   <dir>\MONAZZEM.exe            <- this launcher (renamed from the
//                                    jpackage launcher)
//   <dir>\app\MONAZZEM.cfg       <- config, named after the exe
//   <dir>\app\*.jar              <- application jars
//   <dir>\app\skiko-windows-x64.dll
//   <dir>\runtime\bin\server\jvm.dll
//
// CFG FORMAT (same as jpackage writes):
//   [Application]
//   app.mainclass=com.focusstudy.poc.desktop.MainKt
//   app.classpath=$APPDIR\app\<jar>     (one line per jar)
//   java-options=-D...                  (one line per JVM option)
// $APPDIR is resolved to the directory containing this exe.
//
// BUILD (on a Windows runner with MSVC, e.g. windows-latest):
//   call <vcvarsall.bat> x64
//   cl.exe /nologo /O2 /I"<JDK>\include" /I"<JDK>\include\win32" ^
//     monazzem-launcher.c /link /SUBSYSTEM:WINDOWS /OUT:MONAZZEM.exe
// The /SUBSYSTEM:WINDOWS flag is REQUIRED: without it the launcher is
// a console app and a console window would pop up next to the app.
//
// FAILURE BEHAVIOUR: unlike the jpackage launcher's generic
// "Failed to launch JVM" dialog, this launcher shows a message box
// naming the specific failure (missing cfg/jvm.dll, JNI error,
// missing main class, or the exception main threw, with its class
// and message), so a launch failure is diagnosable from the dialog
// alone. Exit codes: 0 = main returned normally; 2 = missing cfg /
// jvm.dll / entry point; 100 = JNI_CreateJavaVM error; 101 = main
// class not found; 102 = main method not found or main threw.
#include <windows.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <jni.h>

typedef jint (JNICALL *CreateFn)(JavaVM**, void**, void*);

static char g_exeDir[MAX_PATH];
static char g_appDir[MAX_PATH];

static void showError(const char* title, const char* detail) {
    char buf[2048];
    _snprintf(buf, sizeof(buf) - 1, "%s\n\n%s", title, detail ? detail : "");
    buf[sizeof(buf) - 1] = '\0';
    MessageBoxA(NULL, buf, "MONAZZEM", MB_OK | MB_ICONERROR);
}

// Resolve EVERY occurrence of $APPDIR in `value` to the exe dir.
// (The cfg puts $APPDIR mid-value in java-options, e.g.
// java-options=-Dskiko.library.path=$APPDIR\app — the old
// start-only version left it literal, so the JVM resolved it
// against the working directory and skiko failed to load
// (UnsatisfiedLinkError), while the process stayed alive behind
// the error dialog and the old smoke test still passed. Found
// from the MSI dry-run screenshot, run 46253416927.)
// Returns a newly allocated string the caller must free.
static char* resolveAppDir(const char* value) {
    const char* marker = "$APPDIR";
    size_t mlen = strlen(marker);
    size_t elen = strlen(g_exeDir);
    size_t count = 0;
    for (const char* p = value; (p = strstr(p, marker)) != NULL; p += mlen) count++;
    if (count == 0) return _strdup(value);
    size_t outLen = strlen(value) + count * (elen - mlen) + 1;
    char* out = (char*)malloc(outLen);
    if (!out) return NULL;
    char* dst = out;
    const char* src = value;
    const char* hit;
    while ((hit = strstr(src, marker)) != NULL) {
        size_t chunk = (size_t)(hit - src);
        memcpy(dst, src, chunk); dst += chunk;
        memcpy(dst, g_exeDir, elen); dst += elen;
        src = hit + mlen;
    }
    strcpy(dst, src);
    return out;
}

// Read the .cfg next to the exe (app\<exe-base>.cfg). Fills mainClass
// (dotted, e.g. com.foo.MainKt), the classpath entries and the
// java-options. Returns 0 on success.
static int readCfg(const char* cfgPath, char* mainClass, size_t mainClassCap,
                   char*** classpath, int* nClasspath,
                   char*** javaOpts, int* nJavaOpts) {
    FILE* f = fopen(cfgPath, "r");
    if (!f) return -1;
    char line[8192];
    *nClasspath = 0;
    *nJavaOpts = 0;
    *classpath = NULL;
    *javaOpts = NULL;
    mainClass[0] = '\0';
    while (fgets(line, sizeof(line), f)) {
        // Strip trailing CR/LF.
        size_t len = strlen(line);
        while (len > 0 && (line[len - 1] == '\n' || line[len - 1] == '\r'))
            line[--len] = '\0';
        if (len == 0 || line[0] == '[' || line[0] == '#') continue;
        if (strncmp(line, "app.mainclass=", 14) == 0) {
            strncpy(mainClass, line + 14, mainClassCap - 1);
            mainClass[mainClassCap - 1] = '\0';
        } else if (strncmp(line, "app.classpath=", 14) == 0) {
            char* resolved = resolveAppDir(line + 14);
            if (!resolved) { fclose(f); return -2; }
            *classpath = (char**)realloc(*classpath, (*nClasspath + 1) * sizeof(char*));
            (*classpath)[(*nClasspath)++] = resolved;
        } else if (strncmp(line, "java-options=", 13) == 0) {
            char* resolved = resolveAppDir(line + 13);
            if (!resolved) { fclose(f); return -2; }
            *javaOpts = (char**)realloc(*javaOpts, (*nJavaOpts + 1) * sizeof(char*));
            (*javaOpts)[(*nJavaOpts)++] = resolved;
        } else if (line[0] == '-') {
            // Bare -D option (not wrapped in java-options=).
            char* resolved = resolveAppDir(line);
            if (!resolved) { fclose(f); return -2; }
            *javaOpts = (char**)realloc(*javaOpts, (*nJavaOpts + 1) * sizeof(char*));
            (*javaOpts)[(*nJavaOpts)++] = resolved;
        }
    }
    fclose(f);
    if (mainClass[0] == '\0' || *nClasspath == 0) return -3;
    return 0;
}

// Best-effort: turn a thrown Java exception into "Class: message"
// for the error dialog. Returns a static buffer.
static const char* describeException(JNIEnv* env) {
    static char buf[1024];
    jthrowable ex = (*env)->ExceptionOccurred(env);
    if (!ex) { _snprintf(buf, sizeof(buf), "unknown error"); return buf; }
    (*env)->ExceptionClear(env);
    jclass exClass = (*env)->GetObjectClass(env, ex);
    jmethodID toString = (*env)->GetMethodID(env, exClass, "toString", "()Ljava/lang/String;");
    jstring msg = NULL;
    if (toString) msg = (jstring)(*env)->CallObjectMethod(env, ex, toString);
    if (msg) {
        const char* text = (*env)->GetStringUTFChars(env, msg, NULL);
        if (text) {
            _snprintf(buf, sizeof(buf) - 1, "%s", text);
            (*env)->ReleaseStringUTFChars(env, msg, text);
            buf[sizeof(buf) - 1] = '\0';
            return buf;
        }
    }
    _snprintf(buf, sizeof(buf), "exception (toString unavailable)");
    return buf;
}

int WINAPI WinMain(HINSTANCE hInst, HINSTANCE hPrev, LPSTR cmdLine, int show) {
    (void)hInst; (void)hPrev; (void)cmdLine; (void)show;

    // Locate the exe dir: everything else is relative to it.
    char exePath[MAX_PATH];
    if (!GetModuleFileNameA(NULL, exePath, MAX_PATH)) {
        showError("Could not locate MONAZZEM.exe.", NULL);
        return 2;
    }
    strncpy(g_exeDir, exePath, MAX_PATH - 1);
    g_exeDir[MAX_PATH - 1] = '\0';
    char* slash = strrchr(g_exeDir, '\\');
    if (!slash) { showError("Could not locate MONAZZEM.exe.", NULL); return 2; }
    *slash = '\0';
    // Exe base name (without .exe) -> the cfg is app\<base>.cfg.
    const char* exeBase = slash + 1;
    char exeBaseNoExt[MAX_PATH];
    strncpy(exeBaseNoExt, exeBase, MAX_PATH - 1);
    exeBaseNoExt[MAX_PATH - 1] = '\0';
    char* dot = strrchr(exeBaseNoExt, '.');
    if (dot) *dot = '\0';
    _snprintf(g_appDir, MAX_PATH, "%s\\app", g_exeDir);

    char cfgPath[MAX_PATH];
    _snprintf(cfgPath, MAX_PATH, "%s\\%s.cfg", g_appDir, exeBaseNoExt);
    char mainClass[512];
    char** classpath = NULL;
    char** javaOpts = NULL;
    int nClasspath = 0, nJavaOpts = 0;
    int rc = readCfg(cfgPath, mainClass, sizeof(mainClass),
                     &classpath, &nClasspath, &javaOpts, &nJavaOpts);
    if (rc != 0) {
        char detail[1024];
        _snprintf(detail, sizeof(detail),
                  "Config file not found or invalid:\n%s", cfgPath);
        showError("MONAZZEM could not read its configuration.", detail);
        return 2;
    }

    // Join the classpath entries with ';' into one JVM option.
    size_t cpLen = 1;
    for (int i = 0; i < nClasspath; i++) cpLen += strlen(classpath[i]) + 1;
    char* cpOpt = (char*)malloc(cpLen + 32);
    if (!cpOpt) { showError("Out of memory.", NULL); return 2; }
    strcpy(cpOpt, "-Djava.class.path=");
    for (int i = 0; i < nClasspath; i++) {
        if (i > 0) strcat(cpOpt, ";");
        strcat(cpOpt, classpath[i]);
    }

    // The bundled runtime: <exe-dir>\runtime\bin\server\jvm.dll.
    // Put runtime\bin on the DLL search path first so jvm.dll's own
    // dependencies resolve.
    char runtimeBin[MAX_PATH];
    _snprintf(runtimeBin, MAX_PATH, "%s\\runtime\\bin", g_exeDir);
    SetDllDirectoryA(runtimeBin);
    char jvmDll[MAX_PATH];
    _snprintf(jvmDll, MAX_PATH, "%s\\server\\jvm.dll", runtimeBin);
    HMODULE h = LoadLibraryA(jvmDll);
    if (!h) {
        char detail[1024];
        _snprintf(detail, sizeof(detail),
                  "Could not load the bundled Java runtime:\n%s\n(Windows error %lu)",
                  jvmDll, (unsigned long)GetLastError());
        showError("MONAZZEM could not start its Java runtime.", detail);
        return 2;
    }
    CreateFn create = (CreateFn)GetProcAddress(h, "JNI_CreateJavaVM");
    if (!create) {
        showError("MONAZZEM could not start its Java runtime.",
                  "JNI_CreateJavaVM was not found in jvm.dll.");
        return 2;
    }

    // Build the JVM options: classpath first, then the cfg's options.
    int nOptions = 1 + nJavaOpts;
    JavaVMOption* opts = (JavaVMOption*)calloc(nOptions, sizeof(JavaVMOption));
    if (!opts) { showError("Out of memory.", NULL); return 2; }
    opts[0].optionString = cpOpt;
    opts[0].extraInfo = NULL;
    for (int i = 0; i < nJavaOpts; i++) {
        opts[1 + i].optionString = javaOpts[i];
        opts[1 + i].extraInfo = NULL;
    }
    JavaVMInitArgs args;
    args.version = JNI_VERSION_1_8;
    args.nOptions = nOptions;
    args.options = opts;
    args.ignoreUnrecognized = JNI_TRUE;

    JavaVM* vm = NULL;
    JNIEnv* env = NULL;
    jint jrc = create(&vm, (void**)&env, &args);
    if (jrc != 0 || !env) {
        char detail[256];
        _snprintf(detail, sizeof(detail),
                  "JNI_CreateJavaVM returned %d.", (int)jrc);
        showError("MONAZZEM could not create the Java virtual machine.", detail);
        return 100;
    }

    // FindClass wants slashes: com.foo.MainKt -> com/foo/MainKt.
    char mainSlash[512];
    strncpy(mainSlash, mainClass, sizeof(mainSlash) - 1);
    mainSlash[sizeof(mainSlash) - 1] = '\0';
    for (char* p = mainSlash; *p; p++) if (*p == '.') *p = '/';
    jclass cls = (*env)->FindClass(env, mainSlash);
    if (!cls) {
        char detail[1024];
        _snprintf(detail, sizeof(detail),
                  "Main class not found: %s\n(The app files may be incomplete - "
                  "re-extract the ZIP.)", mainClass);
        if ((*env)->ExceptionOccurred(env)) (*env)->ExceptionClear(env);
        showError("MONAZZEM could not find its main class.", detail);
        return 101;
    }
    jmethodID mid = (*env)->GetStaticMethodID(env, cls, "main", "([Ljava/lang/String;)V");
    if (!mid) {
        if ((*env)->ExceptionOccurred(env)) (*env)->ExceptionClear(env);
        showError("MONAZZEM could not find its main method.",
                  "The main class has no main(String[]) method.");
        return 102;
    }
    jclass stringCls = (*env)->FindClass(env, "java/lang/String");
    if (!stringCls) {
        if ((*env)->ExceptionOccurred(env)) (*env)->ExceptionClear(env);
        showError("MONAZZEM could not start.",
                  "java.lang.String was not found in the runtime.");
        return 102;
    }
    jobjectArray mainArgs = (*env)->NewObjectArray(env, 0, stringCls, NULL);
    (*env)->CallStaticVoidMethod(env, cls, mid, mainArgs);
    if ((*env)->ExceptionOccurred(env)) {
        const char* what = describeException(env);
        char detail[1200];
        _snprintf(detail, sizeof(detail), "%s", what);
        showError("MONAZZEM failed to start.", detail);
        return 102;
    }
    // main() returned (the window was closed): clean exit.
    if (vm) (*vm)->DestroyJavaVM(vm);
    return 0;
}
