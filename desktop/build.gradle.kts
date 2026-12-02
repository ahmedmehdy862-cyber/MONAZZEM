import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    // إلزامي منذ Kotlin 2.0: مترجم Compose مطلوب لأي وحدة تستخدم
    // Compose Multiplatform؛ بدونه يفشل تهيئة :desktop بخطأ
    // «Since Kotlin 2.0.0 to use Compose Multiplatform you must apply
    // "org.jetbrains.kotlin.plugin.compose" plugin» — وهذا ما كسر
    // تشغيل إصدار أندرويد 0.34.0 (تهيئة كل المشاريع تتم حتى عند بناء
    // :app وحدها). الإصدار من الجذري (2.2.10، نفس :app).
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("app.cash.sqldelight")
}

/**
 * نسخة ويندوز من مُنظِّم — Compose Multiplatform لسطح المكتب (JVM).
 *
 * لا يعاد هيكلة :app هنا: كود سطح المكتب مستقل تمامًا ويشارك أندرويد على مستوى
 * البروتوكول فقط (نفس نقاط /api/sync ونفس أشكال السجلات ونفس مخطط جداول
 * SQLite المنسوخ من StudyDb). فصل وحدة pure-Kotlin مشتركة كان يتطلب نقل
 * SyncPayload/SyncMetadata/نماذج StudyDb خارج :app، أي إعادة هيكلة لوحدة
 * أندرويد — مرفوض في هذه المرحلة (انظر desktop/README.md).
 *
 * الإصدارات (مصدر الحقيقة: build.gradle.kts الجذري):
 *   Kotlin 2.2.10، Compose Multiplatform 1.9.3، SQLDelight 2.2.1،
 *   kotlinx-serialization-json 1.9.0، kotlinx-coroutines 1.10.2، JDK 17.
 */

// مصدر واحد للإصدار: نسخة تطبيق أندرويد (app/build.gradle.kts) فقط.
// لا يُمرَّر الإصدار عبر -P إطلاقًا: على windows-latest تُقطَّع القيمة
// المنقّطة في سطر الأوامر — ‎-PdesktopVersion=0.34.0 وصلت خاصية "0" +
// مهمة ".34.0" (runs 45753643685 / 45752350562). وأي فشل في قراءة
// الإصدار من الملف يفشل التهيئة بخطأ صريح — لا احتياطي صامت برقم قديم.
val appBuildScript = rootProject.file("app/build.gradle.kts").readText()
fun appVersion(pattern: String, what: String): String {
    return Regex(pattern).find(appBuildScript)?.groupValues?.getOrNull(1)
        ?: throw GradleException(
            "Could not read $what from app/build.gradle.kts — " +
            "the desktop module has no silent version fallback; " +
            "fix the app module version line."
        )
}
val desktopVersionName = appVersion(
    """versionName\s*=\s*"([0-9]+\.[0-9]+\.[0-9]+)"""",
    "versionName"
)
val desktopVersionCode = appVersion(
    """versionCode\s*=\s*(\d+)""",
    "versionCode"
)


group = "com.focusstudy.poc"
version = desktopVersionName

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    // SQLDelight على JVM: يضم Xerial sqlite-jdbc؛ لا اعتماديات تشغيل أخرى.
    implementation("app.cash.sqldelight:sqlite-driver:2.2.1")
    // JNA: Windows Credential Manager لحفظ كلمة مرور المزامنة في خزنة
    // النظام — بلا خدمات مدفوعة، ومكتبة مجانية. JNA لا يوفّر ربطًا جاهزًا
    // لـ wincred.h، فالكود يعرّف الربط بنفسه (Advapi32Cred/CredentialW)
    // ولا يحتاج إلا jna الأساسي. على Linux لا يُلمس JNA أبدًا
    // (انظر WindowsCredentialStoreFactory).
    implementation("net.java.dev.jna:jna:5.14.0")
    // مواقيت الصلاة: نفس مكتبة أندرويد (Java خالصة، بلا اعتماد على أندرويد).
    implementation("com.batoulapps.adhan:adhan:1.2.1")
    // صوت الأذان: فك MP3 بجافا خالصة (JLayer، LGPL) لتشغيل نفس ملف أندرويد دون إعادة ترميز.
    implementation("javazoom:jlayer:1.0.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("junit:junit:4.13.2")
}

sqldelight {
    databases {
        create("MonazzemDatabase") {
            packageName.set("com.focusstudy.poc.desktop.db")
            // بلا dialect صريح: الافتراضي SQLite 3.18 يكفي؛ كل SQL في Monazzem.sq
            // أساسي (بلا UPSERT ولا دوال نافذة) ليعمل على هذا الـ dialect.
        }
    }
}

tasks.named<ProcessResources>("processResources") {
    filesMatching("version.properties") { expand("version" to desktopVersionName) }
}

compose.desktop {
    application {
        mainClass = "com.focusstudy.poc.desktop.MainKt"
        nativeDistributions {
            // MSI فقط في v1؛ يُبنى على windows-latest حصرًا (jpackage + WiX).
            targetFormats(TargetFormat.Msi)
            packageName = "com.focusstudy.poc"
            packageVersion = desktopVersionName
            // الوحدات الإضافية لصورة jlink: البلجن لا يحدد وحدات JDK
            // تلقائيًا، وأي وحدة ناقصة تفشل بصمت عند البناء وتظهر
            // ClassNotFoundException عند التشغيل فقط (توثيق JetBrains).
            // java.sql إلزامية: SQLDelight JDBC (sqlite-driver) يفتح قاعدة
            // البيانات عبر java.sql.DriverManager، وبدونها يرمي main
            // NoClassDefFoundError عند أول وصول للقاعدة (Main.kt:19) —
            // التشخيص v2.7 (run 46222215204).
            // java.net.http إلزامية: SyncClient يستخدم java.net.http.HttpClient
            // للمزامنة (SyncClient.kt:144)، وبدونه يرمي main
            // NoClassDefFoundError عند إنشاء DesktopAppState (App.kt:76،
            // Main.kt:20) — التشخيص في smoke test (run 46225916157).
            // الوحدات السبع الأولى هي القائمة التي كان البلجن ينتجها
            // أصلًا (من runtime\release في MSI المنشور 0.34.0)؛ تُسرد
            // صراحةً هنا لأن modules() قد تستبدل القائمة الافتراضية لا
            // أن تضيف إليها، فسردها كلها آمن تحت أيٍّ من التفسيرين.
            // لا تُضف وحدات «احتياطًا»: كل وحدة هنا لها سبب مؤكد
            // باستثناء مسمّى؛ والتشخيص في smoke test يكشف التالية إن وجدت.
            modules(
                "java.base", "java.datatransfer", "java.xml", "java.prefs",
                "java.desktop", "java.logging", "jdk.crypto.ec",
                "java.sql", "java.net.http"
            )
            // نصوص MSI لاتينية فقط (ASCII): jpackage يمرّرها إلى WiX،
            // وقاعدة بيانات MSI لا تدعم Unicode (ترميز الصفحة 0 = ASCII
            // فقط) — نص عربي هنا (vendor/description/copyright) كسر
            // jpackage بالكود 1 في run 45756216948 دون أي تفاصيل في السجل.
            // واجهة التطبيق نفسها تبقى عربية؛ هذا يخص مثبّت ويندوز فقط.
            vendor = "Monazzem"
            description = "Organize your tasks, wird, habits, health, money and mood - the Windows version of Monazzem"
            copyright = "(c) Monazzem"
            // A12: كود ترقية MSI ثابت — بدونه يولّد jpackage كودًا جديدًا كل
            // بناء فيعامل MSI الجديد كتطبيق مختلف بدل ترقية المثبَّت.
            // (بلا توقيع كود: الشهادة غير متوفرة لدى أحمد — محظور، انظر التقرير.)
            windows {
                upgradeUuid = "197920be-e6a8-4a70-b392-7f824d16739d"
            }
        }
    }
}

// إصلاح «Failed to launch JVM» على ويندوز — التشخيص v2.3–v2.5
// (runs 46218853686 / 46220144302 / 46220750773):
// ملف .cfg الذي يكتبه Compose/jpackage في صورة التطبيق يحمل ثلاثة
// مسارات $APPDIR خاطئة، كلها تفتقد مقطع `app\`، بينما MSI يثبّت
// الملفات في `app\`:
//   (1) الـ 51 سطر app.classpath=$APPDIR\<jar> — يجب $APPDIR\app\<jar>
//       (وإلا لا يجد JVM الكلاس الرئيسي أصلًا)؛
//   (2) java-options=-Dskiko.library.path=$APPDIR — يجب $APPDIR\app
//       (وإلا UnsatisfiedLinkError عند بدء Compose)؛
//   (3) java-options=-Dcompose.application.resources.dir=$APPDIR\resources
//       — يجب $APPDIR\app\resources (اتساق).
// يُصحَّح الملف في مكانه بعد createDistributable (قبل أن يأخذه
// packageMsi عبر jpackage ‎--app-image، وقبل أن يُضغط ZIP)، فينال
// الإصلاحُ MSI والـ ZIP معًا. العملية idempotent (لا تعيد الترقيع
// مرتين)، فلا ضرر إن كانت المهمة محدَّثة أو أُعيد تشغيلها.
// ملاحظة: tasks.named("createDistributable") يفشل هنا لأن بلجن Compose
// يسجّل مهام التوزيع في afterEvaluate (أي بعد تنفيذ هذا السكربت) —
// لذا يُستخدم matching + configureEach الذي يطبَّق على المهمة متى
// سُجّلت. (هذا ما كسر التشغيل الأول لبناء ZIP: «Task with name
// 'createDistributable' not found».)
tasks.matching { it.name == "createDistributable" }.configureEach {
    doLast {
        val imageDir = layout.buildDirectory
            .dir("compose/binaries/main/app").get().asFile
        // The .cfg is NOT at the assumed app/app/<name>.cfg in the
        // createDistributable output (run 46224177964) — locate it by
        // search instead of hardcoding the subfolder.
        val cfgFiles = imageDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".cfg") }.toList()
        if (cfgFiles.isEmpty()) {
            val top = imageDir.walkTopDown().maxDepth(2)
                .map { it.relativeTo(imageDir).path }.joinToString(", ")
            logger.warn("Windows cfg patch: no .cfg found under ${imageDir.path}; top entries: $top")
            return@doLast
        }
        for (cfgFile in cfgFiles) {
            patchWindowsCfg(cfgFile)
        }
    }
}

// Patches one installed .cfg in place (see the header comment above
// for why). Idempotent: re-running it on an already-patched cfg
// changes nothing.
fun patchWindowsCfg(cfgFile: java.io.File) {
    if (!cfgFile.isFile) {
        logger.warn("Windows cfg patch: ${cfgFile.path} not found, skipping")
        return
    }
    val original = cfgFile.readText()
    val lines = original.split("\n")
    var nClasspath = 0
    var nSkiko = 0
    var nResources = 0
    val patched = lines.map { raw ->
        val line = raw.removeSuffix("\r")
        when {
            line.startsWith("app.classpath=\$APPDIR\\")
                && !line.startsWith("app.classpath=\$APPDIR\\app\\") -> {
                nClasspath++
                line.replaceFirst("\$APPDIR\\", "\$APPDIR\\app\\")
            }
            line == "java-options=-Dskiko.library.path=\$APPDIR" -> {
                nSkiko++
                "java-options=-Dskiko.library.path=\$APPDIR\\app"
            }
            line == "java-options=-Dcompose.application.resources.dir=\$APPDIR\\resources" -> {
                nResources++
                "java-options=-Dcompose.application.resources.dir=\$APPDIR\\app\\resources"
            }
            else -> line
        }
    }
    if (nClasspath == 0 && nSkiko == 0 && nResources == 0) {
        logger.lifecycle("Windows cfg patch: nothing to patch in ${cfgFile.path} (already fixed or unexpected cfg format)")
        return
    }
    cfgFile.writeText(patched.joinToString("\n"))
    logger.lifecycle(
        "Windows cfg patch: classpath=$nClasspath skiko=$nSkiko resources=$nResources " +
            "in ${cfgFile.path}"
    )
}
