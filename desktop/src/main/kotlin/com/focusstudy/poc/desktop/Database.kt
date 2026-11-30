package com.focusstudy.poc.desktop

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.focusstudy.poc.desktop.db.MonazzemDatabase
import java.io.File

/**
 * معرّفات ويندوز (عقد المزامنة §7): معرّف رقمي ينشئه ويندوز يجب أن يكون
 * سالبًا (`-epochMillis`) حتى لا يصطدم أبدًا بمعرّف AUTOINCREMENT موجب
 * ينشئه أندرويد. سالب متناقص باطراد: `-now` يصغر مع مرور الزمن، وحارس
 * `lastIssued` يمنع التكرار داخل نفس المللي ثانية وعبر إعادة التشغيل.
 * معرّفات الأنواع النصية الجديدة: `w_<millis-base36>`.
 */
object WindowsIds {
    private var lastIssued = 0L

    @Synchronized
    fun next(): Long {
        val candidate = -System.currentTimeMillis()
        lastIssued = minOf(candidate, lastIssued - 1)
        return lastIssued
    }

    fun taskTypeId(): String = "w_" + System.currentTimeMillis().toString(36)
}

/**
 * فتح قاعدة البيانات المحلية وإنشاؤها عند أول تشغيل.
 *
 * الملف: %APPDATA%\Monazzem\monazzem.db على ويندوز (أو ~/.monazzem/monazzem.db
 * على غيره). المخطط الكامل من Monazzem.sq يُنشأ عبر Schema.create — كل
 * الجداول CREATE TABLE IF NOT EXISTS فالاستدعاء آمن عند كل تشغيل.
 */
object DesktopDatabase {
    fun open(dataDir: File): MonazzemDatabase {
        dataDir.mkdirs()
        val driver: SqlDriver =
            JdbcSqliteDriver("jdbc:sqlite:${File(dataDir, "monazzem.db").absolutePath}")
        MonazzemDatabase.Schema.create(driver)
        return MonazzemDatabase(driver)
    }
}

/**
 * مستودع رفيع فوق استعلامات SQLDelight المولّدة. يحاكي دوال StudyDb في :app
 * للعمليات التي تستخدمها واجهة ويندوز، بنفس القواعد (مثال: تسجيل الورد مرة
 * واحدة في اليوم، والمزاج 1..5، والصفحة بين 1 و604).
 *
 * ملاحظة عن الأرقام: أعمدة INTEGER في SQLite تصل كـ Long من SQLDelight،
 * لذا التحويل Long<->Int يتم هنا فقط، لا في الواجهة.
 */
class DesktopRepository(private val db: MonazzemDatabase) {
    private val q get() = db.monazzemQueries

    // ------------------------------------------------------------ مهام
    fun tasks(): List<DesktopTask> = q.selectTasks().executeAsList().map { row ->
        DesktopTask(
            id = row.id,
            title = row.title,
            plannedMinutes = row.planned_minutes.toInt(),
            doneMinutes = row.done_minutes.toInt(),
            isDone = row.is_done == 1L,
            createdAt = row.created_at,
            category = row.category,
            typeId = row.type_id,
            priority = row.priority.toInt(),
            status = row.status,
            dueAt = row.due_at,
            subjectId = row.subject_id,
            recurrence = row.recurrence,
            completedAt = row.completed_at,
        )
    }

    fun task(id: Long): DesktopTask? =
        q.selectTaskById(id).executeAsOneOrNull()?.let { row ->
            DesktopTask(
                id = row.id, title = row.title, plannedMinutes = row.planned_minutes.toInt(),
                doneMinutes = row.done_minutes.toInt(), isDone = row.is_done == 1L,
                createdAt = row.created_at, category = row.category, typeId = row.type_id,
                priority = row.priority.toInt(), status = row.status, dueAt = row.due_at,
                subjectId = row.subject_id, recurrence = row.recurrence,
                completedAt = row.completed_at,
            )
        }

    fun addTask(title: String, plannedMinutes: Int, category: String = "study"): Long {
        require(title.isNotBlank()) { "عنوان المهمة مطلوب" }
        require(plannedMinutes in 1..720) { "المدة بين 1 و 720 دقيقة" }
        val id = WindowsIds.next()
        q.insertTaskWithId(
            id = id,
            title = title.trim(),
            plannedMinutes = plannedMinutes.toLong(),
            createdAt = System.currentTimeMillis(),
            category = category,
            typeId = null,
            priority = 1L,
            dueAt = null,
            subjectId = null,
            recurrence = "none",
        )
        return id
    }

    fun setTaskDone(id: Long, done: Boolean) {
        q.setTaskDone(
            status = if (done) "done" else "todo",
            isDone = if (done) 1L else 0L,
            completedAt = if (done) System.currentTimeMillis() else null,
            id = id,
        )
    }

    fun deleteTask(id: Long) {
        q.deleteSubtasksForTask(id)
        q.deleteTask(id)
    }

    // ------------------------------------------- مواد وأنواع (للمزامنة)
    fun subjects(): List<DesktopSubject> =
        q.selectSubjects().executeAsList().map { DesktopSubject(it.id, it.name) }

    fun taskTypes(): List<DesktopTaskType> =
        q.selectTaskTypes().executeAsList().map { DesktopTaskType(it.id, it.name, it.archived == 1L) }

    /** كتابة سجل قادم من الخادم؛ الأعمدة المحلية فقط (الوصف والملاحظات) لا تُمس. */
    fun insertTaskFromSync(
        id: Long, title: String, minutes: Int, category: String, priority: Int,
        status: String, dueAt: Long?, recurrence: String, subjectId: Long?,
        typeId: String?, isDone: Boolean, createdAt: Long, completedAt: Long?,
    ) {
        q.insertTaskFromSync(id, title, minutes.toLong(), if (isDone) 1L else 0L, createdAt,
            category, typeId, priority.toLong(), status, dueAt, subjectId, recurrence, completedAt)
    }

    fun updateTaskFromSync(
        id: Long, title: String, minutes: Int, category: String, priority: Int,
        status: String, dueAt: Long?, recurrence: String, subjectId: Long?,
        typeId: String?, isDone: Boolean, completedAt: Long?,
    ) {
        q.updateTaskFromSync(title, minutes.toLong(), category, priority.toLong(), status,
            dueAt, recurrence, subjectId, typeId, if (isDone) 1L else 0L, completedAt, id)
    }

    fun insertSubjectFromSync(id: Long, name: String, createdAt: Long) {
        q.insertSubjectFromSync(id, name, createdAt)
    }

    fun updateSubjectFromSync(id: Long, name: String) = q.updateSubjectFromSync(name, id)

    fun deleteSubject(id: Long) = q.deleteSubject(id)

    fun insertTaskTypeFromSync(id: String, name: String, archived: Boolean) {
        q.insertTaskTypeFromSync(id, name, if (archived) 1L else 0L)
    }

    fun updateTaskTypeFromSync(id: String, name: String, archived: Boolean) {
        q.updateTaskTypeFromSync(name, if (archived) 1L else 0L, id)
    }

    fun deleteTaskType(id: String) = q.deleteTaskType(id)

    // ------------------------------------------------------------ عادات
    fun habits(): List<DesktopHabit> =
        q.selectHabits().executeAsList().map { DesktopHabit(it.id, it.name, it.created_at) }

    /** كل العادات بما فيها المؤرشفة — للمزامنة فقط؛ الواجهة تستخدم habits(). */
    fun allHabits(): List<DesktopHabit> =
        q.selectAllHabits().executeAsList().map {
            DesktopHabit(it.id, it.name, it.created_at, it.archived == 1L)
        }

    fun allHabitLogs(): List<HabitLogRow> =
        q.selectAllHabitLogs().executeAsList().map { HabitLogRow(it.habit_id, it.day) }

    fun allWirdLogs(): List<WirdLogRow> =
        q.selectAllWirdLogs().executeAsList().map { WirdLogRow(it.day, it.pages.toInt(), it.surah, it.logged_at) }

    fun allHealthLogs(): List<HealthLog> =
        q.selectAllHealthLogs().executeAsList().map {
            HealthLog(it.day, it.weight, it.sleep_hours, it.water_cups.toInt(), it.exercise_minutes.toInt())
        }

    fun allTransactions(): List<MoneyTransaction> =
        q.selectAllTransactions().executeAsList().map {
            MoneyTransaction(it.id, it.kind, it.amount, it.category, it.note, it.day, it.created_at)
        }

    fun allMoodLogs(): List<MoodLog> =
        q.selectAllMoodLogs().executeAsList().map { MoodLog(it.day, it.mood.toInt()) }

    fun allCalorieLogs(): List<CalorieEntry> =
        q.selectAllCalorieLogs().executeAsList().map {
            CalorieEntry(it.id, it.day, it.name, it.calories.toInt(), it.created_at)
        }

    fun transactionById(id: Long): MoneyTransaction? =
        q.selectTransactionById(id).executeAsOneOrNull()?.let {
            MoneyTransaction(it.id, it.kind, it.amount, it.category, it.note, it.day, it.created_at)
        }

    fun calorieEntryById(id: Long): CalorieEntry? =
        q.selectCalorieEntryById(id).executeAsOneOrNull()?.let {
            CalorieEntry(it.id, it.day, it.name, it.calories.toInt(), it.created_at)
        }

    fun addHabit(name: String): Long {
        require(name.isNotBlank()) { "اسم العادة مطلوب" }
        val id = WindowsIds.next()
        q.insertHabitWithId(id, name.trim(), System.currentTimeMillis())
        return id
    }

    fun deleteHabit(id: Long) {
        q.deleteHabitLogs(id)
        q.deleteHabit(id)
    }

    fun habitDoneDays(habitId: Long, sinceDay: String): Set<String> =
        q.habitDoneDays(habitId, sinceDay).executeAsList().toSet()

    fun setHabitDone(habitId: Long, day: String, done: Boolean) {
        if (done) q.setHabitDone(habitId, day) else q.clearHabitDone(habitId, day)
    }

    // -------------------------------------------------------------- ورد
    fun wirdSettings(): WirdSettings =
        q.selectWirdSettings().executeAsOneOrNull()?.let {
            WirdSettings(
                surah = it.surah.ifBlank { "البقرة" },
                startPage = it.start_page.toInt().coerceAtLeast(1),
                pagesPerDay = it.pages_per_day.toInt().coerceIn(1, 30),
            )
        } ?: WirdSettings()

    fun saveWirdSettings(settings: WirdSettings) {
        require(settings.surah.isNotBlank()) { "اسم السورة مطلوب" }
        require(settings.startPage >= 1) { "صفحة البداية يجب أن تكون 1 أو أكثر" }
        require(settings.pagesPerDay in 1..30) { "عدد صفحات اليوم بين 1 و 30" }
        // تغيير الإعدادات وحده لا يمسح سجل الورد أبدًا — نفس قاعدة أندرويد (M1).
        q.saveWirdSettings(settings.surah.trim(), settings.startPage.toLong(), settings.pagesPerDay.toLong())
    }

    /** false إن كان اليوم مسجّلًا بالفعل فلا يتضاعف العد — نفس قاعدة أندرويد. */
    fun logWird(day: String, pages: Int, surah: String): Boolean {
        if (pages <= 0) return false
        if (wirdLogged(day)) return false
        q.logWird(day, pages.toLong(), surah, System.currentTimeMillis())
        return true
    }

    fun wirdLogged(day: String): Boolean = q.countWirdForDay(day).executeAsOne() > 0L

    fun wirdTotalPages(): Int = q.wirdTotalPages().executeAsOne().toInt()

    // -------------------------------------------------------------- صحة
    fun healthLog(day: String): HealthLog? =
        q.selectHealthLog(day).executeAsOneOrNull()?.let {
            HealthLog(
                day = it.day, weight = it.weight, sleepHours = it.sleep_hours,
                waterCups = it.water_cups.toInt(), exerciseMinutes = it.exercise_minutes.toInt(),
            )
        }

    fun saveHealthLog(log: HealthLog) {
        q.saveHealthLog(log.day, log.weight, log.sleepHours, log.waterCups.toLong(), log.exerciseMinutes.toLong())
    }

    fun calorieEntries(day: String): List<CalorieEntry> =
        q.selectCalorieEntries(day).executeAsList().map {
            CalorieEntry(it.id, it.day, it.name, it.calories.toInt(), it.created_at)
        }

    fun addCalorieEntry(name: String, calories: Int, day: String): Long {
        require(calories > 0) { "السعرات يجب أن تكون أكبر من صفر" }
        val id = WindowsIds.next()
        q.insertCalorieEntryWithId(id, day, name.trim(), calories.toLong(), System.currentTimeMillis())
        return id
    }

    fun deleteCalorieEntry(id: Long) = q.deleteCalorieEntry(id)

    // -------------------------------------------------------------- مال
    fun addTransaction(kind: String, amount: Double, category: String, note: String, day: String): Long {
        require(amount > 0) { "المبلغ يجب أن يكون أكبر من صفر" }
        require(kind == "income" || kind == "expense") { "نوع المعاملة غير معروف" }
        val id = WindowsIds.next()
        q.insertTransactionWithId(id, kind, amount, category.trim(), note.trim(), day, System.currentTimeMillis())
        return id
    }

    fun deleteTransaction(id: Long) = q.deleteTransaction(id)

    fun transactionsForMonth(month: String): List<MoneyTransaction> =
        q.selectTransactionsForMonth("$month%").executeAsList().map {
            MoneyTransaction(it.id, it.kind, it.amount, it.category, it.note, it.day, it.created_at)
        }

    // -------------------------------------------------------------- مزاج
    fun logMood(day: String, mood: Int) {
        q.logMood(day, mood.coerceIn(1, 5).toLong(), System.currentTimeMillis())
    }

    fun moodFor(day: String): Int? = q.moodForDay(day).executeAsOneOrNull()?.toInt()

    fun moodLogsSince(sinceDay: String): List<MoodLog> =
        q.moodLogsSince(sinceDay).executeAsList().map { MoodLog(it.day, it.mood.toInt()) }

    // ------------------------------------------------- جلسات تركيز محلية
    /** taskId = 0 لجلسة بلا مهمة مرتبطة. state: "completed" أو "cancelled". */
    fun logFocusSession(taskId: Long, startedAt: Long, endsAt: Long, state: String) {
        q.insertSession(taskId, startedAt, endsAt, state)
    }

    // --------------------------- قراءات محتوى ويدجت لوحة التحكم (Phase 3)
    // قراءة فقط من الجداول المحلية الحقيقية؛ لا كتابة ولا مزامنة هنا.

    fun goals(): List<DesktopGoal> =
        q.selectGoals().executeAsList().map {
            DesktopGoal(it.id, it.title, it.target.toInt(), it.current.toInt(), it.unit, it.category, it.due_at, it.status)
        }

    fun notes(): List<DesktopNote> =
        q.selectNotes().executeAsList().map {
            DesktopNote(it.id, it.title, it.body, it.category, it.pinned != 0L)
        }

    fun eventsFrom(fromMs: Long): List<DesktopEvent> =
        q.selectEventsFrom(fromMs).executeAsList().map {
            DesktopEvent(it.id, it.title, it.kind, it.subject_id, it.task_id, it.starts_at, it.ends_at)
        }

    fun examsFrom(fromMs: Long): List<DesktopExam> =
        q.selectExamsFrom(fromMs).executeAsList().map {
            DesktopExam(it.id, it.subject_id, it.title, it.at, it.kind)
        }

    fun pendingReminders(fromMs: Long): List<DesktopReminder> =
        q.selectRemindersPending(fromMs).executeAsList().map {
            DesktopReminder(it.id, it.task_id, it.kind, it.fire_at, it.state)
        }

    fun skills(): List<DesktopSkill> =
        q.selectSkills().executeAsList().map {
            DesktopSkill(it.id, it.name, it.category, it.level.toInt(), it.target_level.toInt(), it.minutes.toInt())
        }

    fun sessionsSince(fromMs: Long): List<DesktopSession> =
        q.selectSessionsSince(fromMs).executeAsList().map {
            DesktopSession(it.id, it.task_id, it.started_at, it.ends_at, it.state)
        }

    fun exerciseLogsForDay(day: String): List<DesktopExerciseLog> =
        q.selectExerciseLogsForDay(day).executeAsList().map {
            DesktopExerciseLog(it.id, it.day, it.exercise_id, it.done != 0L)
        }

    fun subjectsFull(): List<DesktopSubjectFull> =
        q.selectSubjectsFull().executeAsList().map {
            DesktopSubjectFull(it.id, it.name, it.goal_minutes.toInt())
        }

    // ------------------------------------------- كتابة شاشات التكافؤ (المرحلة 5)

    fun addNote(title: String, body: String, category: String = ""): Long {
        val now = System.currentTimeMillis()
        q.insertNote(title.trim(), body, category, now, now)
        return q.lastInsertRowId().executeAsOne()
    }

    fun deleteNote(id: Long) = q.deleteNote(id)

    fun addSubject(name: String): Long {
        q.insertSubject(name.trim(), System.currentTimeMillis())
        return q.lastInsertRowId().executeAsOne()
    }

    fun addExam(subjectId: Long, title: String, at: Long): Long {
        q.insertExam(subjectId, title.trim(), at)
        return q.lastInsertRowId().executeAsOne()
    }

    fun deleteExam(id: Long) = q.deleteExam(id)

    fun addEvent(title: String, startsAt: Long, endsAt: Long, subjectId: Long? = null): Long {
        q.insertEvent(title.trim(), subjectId, startsAt, endsAt)
        return q.lastInsertRowId().executeAsOne()
    }

    fun updateTask(id: Long, title: String, minutes: Int, priority: Int, dueAt: Long?) {
        require(title.isNotBlank()) { "عنوان المهمة مطلوب" }
        q.updateTask(title.trim(), minutes.toLong(), priority.toLong(), dueAt, id)
    }

    fun supportMessages(): List<DesktopSupportMessage> =
        q.selectSupportMessages().executeAsList().map {
            DesktopSupportMessage(it.id, it.user_name, it.contact, it.body, it.status, it.created_at)
        }

    /** يحفظ رسالة الدعم محليًا أولًا (status = "local")؛ يُحدَّث إلى "sent" بعد قبول الخادم. */
    fun insertSupportMessage(userName: String, contact: String, body: String): Long {
        q.insertSupportMessage(userName, contact, body, "local", System.currentTimeMillis())
        return q.lastInsertRowId().executeAsOne()
    }

    fun updateSupportStatus(id: Long, status: String) = q.updateSupportStatus(status, id)

    fun logNotification(kind: String, action: String) {
        val now = System.currentTimeMillis()
        q.insertNotificationLog(kind, now, now, action)
    }

    fun notificationLog(): List<DesktopNotificationEntry> =
        q.selectNotificationLog().executeAsList().map {
            DesktopNotificationEntry(it.id, it.kind, it.scheduled_at, it.action)
        }

    fun userName(): String = q.selectUserProfileName().executeAsOneOrNull().orEmpty()

    fun saveUserName(name: String) = q.saveUserProfileName(name.trim(), System.currentTimeMillis())

    // --------------------------------------------------------- sync_meta
    fun syncMeta(key: String): String? = q.selectSyncMeta(key).executeAsOneOrNull()

    fun putSyncMeta(key: String, value: String) = q.putSyncMeta(key, value)

    // ------------------------------------------- تطبيق سجلات واردة (pull)
    fun insertHabitFromSync(id: Long, name: String, createdAt: Long, archived: Boolean) {
        q.insertHabitFromSync(id, name, createdAt, if (archived) 1L else 0L)
    }

    fun updateHabitFromSync(id: Long, name: String, archived: Boolean) {
        q.updateHabitFromSync(name, if (archived) 1L else 0L, id)
    }

    fun insertHabitLogFromSync(habitId: Long, day: String) = q.insertHabitLogFromSync(habitId, day)

    fun deleteHabitLog(habitId: Long, day: String) = q.deleteHabitLog(habitId, day)

    fun upsertWirdFromSync(day: String, pages: Int, surah: String) {
        q.upsertWirdFromSync(day, pages.toLong(), surah, System.currentTimeMillis())
    }

    fun deleteWirdLog(day: String) = q.deleteWirdLog(day)

    fun upsertHealthFromSync(log: HealthLog) {
        q.upsertHealthFromSync(log.day, log.weight, log.sleepHours, log.waterCups.toLong(), log.exerciseMinutes.toLong())
    }

    fun deleteHealthLog(day: String) = q.deleteHealthLog(day)

    fun insertTransactionFromSync(tx: MoneyTransaction) {
        q.insertTransactionWithId(tx.id, tx.kind, tx.amount, tx.category, tx.note, tx.day, tx.createdAt)
    }

    fun upsertMoodFromSync(day: String, mood: Int) {
        q.upsertMoodFromSync(day, mood.toLong(), System.currentTimeMillis())
    }

    fun deleteMoodLog(day: String) = q.deleteMoodLog(day)

    fun insertCalorieFromSync(entry: CalorieEntry) {
        q.insertCalorieEntryWithId(entry.id, entry.day, entry.name, entry.calories.toLong(), entry.createdAt)
    }

    // ------------------------------------------- تخصيص v36 (محلي فقط — D-3)
    //
    // مرآة ترحيل أندرويد v19: tasbeeh_counts وdashboards وwidget_instances
    // وtheme_settings. محلي فقط بالتصميم: لا توجد هذه البيانات في قائمة
    // مزامنة الخادم العشرة، ولا تستدعي أي دالة هنا طبقة المزامنة، ولا
    // تُمرَّر عبر noteSyncChange/refresh (شاشة التسبيح تعيد قراءة حالتها
    // المحلية مباشرة). قاعدة سطح المكتب نصية (plaintext) — فجوة موثقة
    // ومقبولة (D-5)؛ لا SQLCipher في v36 (D-7). الصورة الشخصية لا تمسّ
    // هنا إطلاقًا: التسبيح أرقام فقط، ولا ويدجت للملف الشخصي.

    /** يوم كامل من عدّاد التسبيح: الأعداد والأهداف لكل ذكر. */
    fun tasbeehDay(day: String): TasbeehDayData {
        val counts = LinkedHashMap<String, Int>()
        val targets = LinkedHashMap<String, Int>()
        for (row in q.selectTasbeehDay(day).executeAsList()) {
            if (TasbeehDhikrs.byKey(row.dhikr_key) == null) continue
            counts[row.dhikr_key] = row.count.toInt().coerceAtLeast(0)
            targets[row.dhikr_key] = row.target.toInt().coerceIn(1, TasbeehCounter.MAX_TARGET)
        }
        return TasbeehDayData(day = day, counts = counts, targets = targets)
    }

    /** +1 لهذا الذكر اليوم؛ يعيد العدد الجديد. */
    fun tasbeehIncrement(dhikrKey: String, day: String, target: Int): Int {
        val dhikr = TasbeehDhikrs.requireKey(dhikrKey)
        val safeTarget = TasbeehCounter.coerceTarget(target)
        val now = System.currentTimeMillis()
        q.insertTasbeehRowIfAbsent(dhikr.key, day, safeTarget.toLong(), now)
        q.incrementTasbeeh(updatedAt = now, dhikrKey = dhikr.key, day = day)
        return tasbeehDay(day).countFor(dhikr.key)
    }

    /** -1 لهذا الذكر اليوم، ولا ينزل أبدًا تحت الصفر؛ يعيد العدد الجديد. */
    fun tasbeehDecrement(dhikrKey: String, day: String): Int {
        TasbeehDhikrs.requireKey(dhikrKey)
        q.decrementTasbeeh(updatedAt = System.currentTimeMillis(), dhikrKey = dhikrKey, day = day)
        return tasbeehDay(day).countFor(dhikrKey)
    }

    /** يصفّر عدد ذكر واحد لليوم (هدفه يبقى). */
    fun tasbeehReset(dhikrKey: String, day: String) {
        TasbeehDhikrs.requireKey(dhikrKey)
        q.resetTasbeeh(updatedAt = System.currentTimeMillis(), dhikrKey = dhikrKey, day = day)
    }

    /** يصفّر كل الأذكار لليوم («تصفير اليوم»). */
    fun tasbeehResetDay(day: String) {
        q.resetTasbeehDay(day)
    }

    fun tasbeehSetTarget(dhikrKey: String, day: String, target: Int) {
        val dhikr = TasbeehDhikrs.requireKey(dhikrKey)
        val safeTarget = TasbeehCounter.coerceTarget(target)
        val now = System.currentTimeMillis()
        q.insertTasbeehRowIfAbsent(dhikr.key, day, safeTarget.toLong(), now)
        q.setTasbeehTarget(target = safeTarget.toLong(), updatedAt = now, dhikrKey = dhikr.key, day = day)
    }

    /** كل لوحات التحكم المحفوظة، كل منها بمثيلاتها بترتيب العرض. */
    fun dashboards(): List<DashboardLayout> =
        q.selectDashboards().executeAsList().map { row ->
            DashboardLayout(
                id = row.id,
                name = row.name,
                instances = widgetInstances(row.id),
                updatedAt = row.updated_at
            )
        }

    private fun widgetInstances(dashboardId: String): List<WidgetInstance> =
        q.selectWidgetInstances(dashboardId).executeAsList().mapNotNull { row ->
            // مثيل لويدجت غير معروف يُسقَط عند القراءة (قد يأتي من نسخة أحدث).
            if (WidgetRegistry.byId(row.widget_id) == null) return@mapNotNull null
            WidgetInstance(
                id = row.id,
                widgetId = row.widget_id,
                position = row.position.toInt(),
                size = WidgetSize.from(row.size),
                visible = row.visible != 0L,
                settings = PersonalizationJson.decodeSettings(row.settings)
            )
        }

    /** يحفظ لوحة التحكم (يُبقي علم is_active) ويعيد كتابة مثيلاتها. */
    fun saveDashboard(layout: DashboardLayout) {
        require(layout.id.isNotBlank()) { "معرّف لوحة التحكم مطلوب" }
        require(layout.name.isNotBlank()) { "اسم لوحة التحكم مطلوب" }
        q.insertDashboardRow(layout.id, layout.name.trim(), layout.updatedAt)
        q.updateDashboardRow(layout.name.trim(), layout.updatedAt, layout.id)
        q.deleteWidgetInstances(layout.id)
        for (instance in layout.orderedInstances) {
            if (WidgetRegistry.byId(instance.widgetId) == null) continue
            q.insertWidgetInstance(
                id = instance.id,
                dashboardId = layout.id,
                widgetId = instance.widgetId,
                position = instance.position.toLong(),
                size = instance.size.key,
                visible = if (instance.visible) 1L else 0L,
                settings = PersonalizationJson.encodeSettings(instance.settings),
                updatedAt = layout.updatedAt
            )
        }
    }

    fun deleteDashboard(id: String) {
        q.deleteWidgetInstances(id)
        q.deleteDashboardRow(id)
    }

    fun activeDashboardId(): String? = q.selectActiveDashboardId().executeAsOneOrNull()

    fun setActiveDashboardId(id: String) {
        q.clearActiveDashboards()
        q.setDashboardActive(id)
    }

    /** إعدادات السمة (صف واحد)؛ القيم الافتراضية إن لم يُحفظ الصف أبدًا. */
    fun themeSettings(): ThemeSettings =
        q.selectThemeSettings().executeAsOneOrNull()?.let { row ->
            ThemeSettings(
                themeKey = row.theme_key.ifBlank { "system" },
                darkOverride = row.dark_override?.let { it != 0L },
                accentArgb = row.accent_argb,
                backgroundArgb = row.background_argb,
                cardArgb = row.card_argb,
                primaryArgb = row.primary_argb,
                textArgb = row.text_argb,
                cornerRadiusDp = row.corner_radius_dp?.toFloat(),
                cardStyleKey = row.card_style,
                spacingDp = row.spacing_dp?.toFloat(),
                fontScale = row.font_scale?.toFloat(),
                densityKey = row.density
            )
        } ?: ThemeSettings()

    fun saveThemeSettings(settings: ThemeSettings) {
        q.saveThemeSettings(
            themeKey = settings.themeKey,
            darkOverride = settings.darkOverride?.let { if (it) 1L else 0L },
            accentArgb = settings.accentArgb,
            backgroundArgb = settings.backgroundArgb,
            cardArgb = settings.cardArgb,
            primaryArgb = settings.primaryArgb,
            textArgb = settings.textArgb,
            cornerRadiusDp = settings.cornerRadiusDp?.toDouble(),
            cardStyle = settings.cardStyleKey,
            spacingDp = settings.spacingDp?.toDouble(),
            fontScale = settings.fontScale?.toDouble(),
            density = settings.densityKey,
            updatedAt = System.currentTimeMillis()
        )
    }
}
