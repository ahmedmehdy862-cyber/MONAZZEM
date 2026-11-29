// Native C host for the JVM diagnostic (v2.3).
// The PowerShell/.NET P/Invoke host crashes on JNI_CreateJavaVM for ANY JVM
// (host_crash, run 46217833170), so this native program tests the bundled
// jvm.dll without .NET in the way: LoadLibrary + JNI_CreateJavaVM +
// FindClass(app.mainclass). Compiled on the runner with cl.exe (see the
// windows-jvm-diagnostic-v2.yml "Native C host" step).
//
// Usage: nativehost.exe <jvm.dll> [jvm-option ...]
//   0 options -> VM creation only.
//   N options -> VM creation with those options, then FindClass.
// Exit: 0 = JNI rc=0 and FindClass OK; 100 = JNI returned an error;
//       101 = JNI ok but FindClass failed; 2 = LoadLibrary/GetProcAddress
//       failed. A native crash exits with the Windows crash code.
#include <windows.h>
#include <stdio.h>
#include <string.h>
#include <jni.h>

typedef jint (JNICALL *CreateFn)(JavaVM**, void**, void*);

int main(int argc, char** argv) {
    if (argc < 2) {
        printf("usage: nativehost <jvm.dll> [jvm-option ...]\n");
        return 2;
    }
    HMODULE h = LoadLibraryA(argv[1]);
    if (!h) {
        printf("LoadLibrary FAIL err=%lu\n", (unsigned long)GetLastError());
        return 2;
    }
    printf("LoadLibrary OK handle=%p\n", (void*)h);
    CreateFn create = (CreateFn)GetProcAddress(h, "JNI_CreateJavaVM");
    if (!create) {
        printf("GetProcAddress FAIL err=%lu\n", (unsigned long)GetLastError());
        return 2;
    }
    printf("GetProcAddress OK\n");

    JavaVMOption opts[64];
    JavaVMInitArgs args;
    args.version = JNI_VERSION_1_8;
    args.nOptions = argc - 2;
    if (args.nOptions > 64) {
        printf("too many options: %d\n", args.nOptions);
        return 2;
    }
    args.options = opts;
    args.ignoreUnrecognized = JNI_TRUE;
    for (int i = 0; i < args.nOptions; i++) {
        opts[i].optionString = argv[2 + i];
        opts[i].extraInfo = NULL;
    }
    JavaVM* vm = NULL;
    JNIEnv* env = NULL;
    printf("calling JNI_CreateJavaVM version=0x%x options=%d\n",
           (unsigned)args.version, args.nOptions);
    fflush(stdout);
    jint rc = create(&vm, (void**)&env, &args);
    printf("JNI_CreateJavaVM rc=%d\n", (int)rc);
    fflush(stdout);
    if (rc != 0) return 100;
    if (!env) {
        printf("JNIEnv is null\n");
        return 100;
    }
    jclass cls = (*env)->FindClass(env, "com/focusstudy/poc/desktop/MainKt");
    if (!cls) {
        printf("FindClass MainKt FAILED\n");
        if ((*env)->ExceptionOccurred(env)) {
            (*env)->ExceptionDescribe(env);
            (*env)->ExceptionClear(env);
        }
        return 101;
    }
    printf("FindClass MainKt OK\n");
    return 0;
}
