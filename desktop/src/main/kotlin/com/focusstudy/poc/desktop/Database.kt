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

    // -------------------------------------------------------------- سجل الصلاة
    fun setPrayerStatus(day: java.time.LocalDate, slot: PrayerSlot, status: PrayerStatus, congregation: Boolean) {
        q.upsertPrayerLog(day.toString(), slot.key, status.key, if (congregation) 1L else 0L, System.currentTimeMillis())
    }

    /** كل أيام سجل الصلاة للمزامنة الاختيارية: اليوم إلى (مفتاح الصلاة إلى (الحالة، الجماعة)). */
    internal fun allPrayerDaysForSync(): Map<String, Map<String, Pair<String, Boolean>>> {
        val out = java.util.TreeMap<String, MutableMap<String, Pair<String, Boolean>>>()
        for (row in q.selectAllPrayerLog().executeAsList()) {
            val slot = PrayerSlot.fromKey(row.slot) ?: continue
            val status = PrayerStatus.fromKey(row.status) ?: continue
            out.getOrPut(row.day) { LinkedHashMap() }[slot.key] = status.key to (row.congregation == 1L)
        }
        return out
    }

    internal fun deletePrayerDayFromSync(day: String) { q.deletePrayerLogDay(day) }

    /** السجل الوارد هو اليوم كله: يُستبدل ما عندنا لذلك اليوم بصلواته. */
    internal fun replacePrayerDayFromSync(day: String, entries: Map<String, Pair<String, Boolean>>, updatedAt: Long) {
        if (runCatching { java.time.LocalDate.parse(day) }.isFailure) return
        q.deletePrayerLogDay(day)
        for ((slotKey, entry) in entries) {
            val slot = PrayerSlot.fromKey(slotKey) ?: continue
            val status = PrayerStatus.fromKey(entry.first) ?: continue
            q.upsertPrayerLog(day, slot.key, status.key, if (entry.second) 1L else 0L, updatedAt)
        }
    }

    fun clearPrayerStatus(day: java.time.LocalDate, slot: PrayerSlot) {
        q.deletePrayerLog(day.toString(), slot.key)
    }

    fun prayerHistory(from: java.time.LocalDate, to: java.time.LocalDate): PrayerHistory {
        val out = HashMap<java.time.LocalDate, MutableMap<PrayerSlot, PrayerEntry>>()
        for (row in q.selectPrayerLogRange(from.toString(), to.toString()).executeAsList()) {
            val date = runCatching { java.time.LocalDate.parse(row.day) }.getOrNull() ?: continue
            val slot = PrayerSlot.fromKey(row.slot) ?: continue
            val status = PrayerStatus.fromKey(row.status) ?: continue
            out.getOrPut(date) { HashMap() }[slot] = PrayerEntry(status, row.congregation == 1L)
        }
        return out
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

    // ------------------------------------------- أهداف وملاحظات ومهارات (محلية)
    fun addSubject(name: String) {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "اسم المادة فارغ" }
        q.insertSubjectFromSync(WindowsIds.next(), clean, System.currentTimeMillis())
    }

    fun courses(): List<DesktopCourse> = q.selectCourses().executeAsList().map {
        DesktopCourse(it.id, it.title, it.provider, it.kind, it.lessons_total.toInt(), it.lessons_done.toInt(), it.due_at, it.goal_id, it.status, it.created_at)
    }

    fun addCourse(title: String, provider: String, kind: String, lessonsTotal: Int, dueAt: Long?, goalId: Long? = null) {
        if (title.isBlank()) return
        q.insertCourse(title.trim(), provider.trim(), DesktopCourse.cleanKind(kind), lessonsTotal.coerceIn(1, 2000).toLong(), dueAt, goalId, System.currentTimeMillis())
    }

    fun setCourseLessons(id: Long, done: Int) = q.updateCourseLessons(done.toLong(), id)

    fun deleteCourse(id: Long) = q.deleteCourse(id)

    fun upsertCourseFromSync(id: Long, title: String, provider: String, kind: String, total: Int, done: Int, dueAt: Long?, goalId: Long?, createdAt: Long) =
        q.upsertCourseFromSync(id, title, provider, DesktopCourse.cleanKind(kind), total.toLong(), done.toLong(), dueAt, goalId,
            if (done >= total) "done" else "active", createdAt)

    fun goals(): List<DesktopGoal> = q.selectGoals().executeAsList().map {
        DesktopGoal(it.id, it.title, it.target.toInt(), it.current.toInt(), it.unit, it.due_at, it.status)
    }

    fun addGoal(title: String, target: Int, unit: String, dueAt: Long?) {
        require(title.isNotBlank()) { "عنوان الهدف فارغ" }
        q.insertGoal(title.trim(), target.coerceAtLeast(1).toLong(), unit.ifBlank { "خطوة" }, dueAt, System.currentTimeMillis())
    }

    fun setGoalProgress(goal: DesktopGoal, current: Int) {
        val c = current.coerceIn(0, goal.target)
        q.updateGoalProgress(c.toLong(), if (c >= goal.target) "done" else "active", goal.id)
    }

    fun deleteGoal(id: Long) = q.deleteGoal(id)

    fun notes(): List<DesktopNote> = q.selectNotes().executeAsList().map {
        DesktopNote(it.id, it.title, it.body, it.pinned == 1L, it.updated_at)
    }

    fun saveNote(id: Long?, title: String, body: String) {
        if (title.isBlank() && body.isBlank()) return
        val now = System.currentTimeMillis()
        if (id == null) q.insertNote(title.trim(), body, now) else q.updateNote(title.trim(), body, now, id)
    }

    fun setNotePinned(id: Long, pinned: Boolean) = q.setNotePinned(if (pinned) 1L else 0L, id)

    fun deleteNote(id: Long) = q.deleteNote(id)

    fun skills(): List<DesktopSkill> = q.selectSkills().executeAsList().map {
        DesktopSkill(it.id, it.name, it.level.toInt(), it.target_level.toInt(), it.minutes.toInt())
    }

    fun addSkill(name: String) {
        require(name.isNotBlank()) { "اسم المهارة فارغ" }
        q.insertSkill(name.trim(), System.currentTimeMillis())
    }

    fun practiceSkill(id: Long, minutes: Int) = q.practiceSkill(minutes.toLong(), System.currentTimeMillis(), id)

    fun setSkillLevel(id: Long, level: Int) = q.setSkillLevel(level.coerceIn(1, 5).toLong(), id)

    fun deleteSkill(id: Long) = q.deleteSkill(id)

    fun exams(): List<DesktopExam> = q.selectExams().executeAsList().map {
        DesktopExam(it.id, it.subject_id, it.title, it.at)
    }

    fun addExam(subjectId: Long, title: String, at: Long) {
        require(title.isNotBlank()) { "عنوان الاختبار فارغ" }
        q.insertExam(subjectId, title.trim(), at)
    }

    fun deleteExam(id: Long) = q.deleteExam(id)

    fun events(): List<DesktopEvent> = q.selectEvents().executeAsList().map {
        DesktopEvent(it.id, it.title, it.starts_at, it.ends_at)
    }

    fun addEvent(title: String, startsAt: Long, endsAt: Long) {
        require(title.isNotBlank()) { "عنوان الحدث فارغ" }
        q.insertEvent(title.trim(), startsAt, endsAt.coerceAtLeast(startsAt))
    }

    fun deleteEvent(id: Long) = q.deleteEvent(id)

    // ---- مزامنة مشفرة: goals, events, exams, skills, notes (نفس حقول أندرويد حرفيًا) ----

    /** kind → (id → حقول). للبناء والمقارنة؛ لا تحتوي id/updatedAt. */
    fun parityFields(): Map<String, Map<String, Map<String, Any>>> {
        val out = LinkedHashMap<String, MutableMap<String, Map<String, Any>>>()
        for (kind in listOf("goals", "events", "exams", "skills", "notes", "courses")) out[kind] = LinkedHashMap()
        for (g in q.selectGoals().executeAsList()) {
            val f = LinkedHashMap<String, Any>()
            f["title"] = g.title; f["target"] = g.target.toInt(); f["current"] = g.current.toInt()
            f["unit"] = g.unit; f["category"] = g.category
            g.due_at?.let { f["dueAt"] = it }
            f["status"] = g.status; f["createdAt"] = g.created_at
            out.getValue("goals")[g.id.toString()] = f
        }
        for (c in q.selectCourses().executeAsList()) {
            val f = LinkedHashMap<String, Any>()
            f["title"] = c.title; f["provider"] = c.provider; f["kind"] = c.kind
            f["lessonsTotal"] = c.lessons_total.toInt(); f["lessonsDone"] = c.lessons_done.toInt()
            c.due_at?.let { f["dueAt"] = it }
            c.goal_id?.let { f["goalId"] = it }
            f["status"] = c.status; f["createdAt"] = c.created_at
            out.getValue("courses")[c.id.toString()] = f
        }
        for (e in q.selectEvents().executeAsList()) {
            val f = LinkedHashMap<String, Any>()
            f["title"] = e.title; f["kind"] = e.kind; f["startsAt"] = e.starts_at; f["endsAt"] = e.ends_at; f["notes"] = e.notes
            out.getValue("events")[e.id.toString()] = f
        }
        for (x in q.selectExams().executeAsList()) {
            val f = LinkedHashMap<String, Any>()
            f["subjectId"] = x.subject_id.toString(); f["title"] = x.title; f["at"] = x.at; f["kind"] = x.kind
            out.getValue("exams")[x.id.toString()] = f
        }
        for (s in q.selectSkills().executeAsList()) {
            val f = LinkedHashMap<String, Any>()
            f["name"] = s.name; f["category"] = s.category; f["level"] = s.level.toInt()
            f["targetLevel"] = s.target_level.toInt(); f["minutes"] = s.minutes.toInt()
            f["lastPracticedAt"] = s.last_practiced_at; f["createdAt"] = s.created_at
            out.getValue("skills")[s.id.toString()] = f
        }
        for (n in q.selectNotes().executeAsList()) {
            val f = LinkedHashMap<String, Any>()
            f["title"] = n.title; f["body"] = n.body; f["category"] = n.category
            f["pinned"] = n.pinned == 1L; f["createdAt"] = n.created_at; f["noteUpdatedAt"] = n.updated_at
            out.getValue("notes")[n.id.toString()] = f
        }
        return out
    }

    fun subjectExistsForSync(id: Long): Boolean = subjects().any { it.id == id }

    fun upsertGoalFromSync(id: Long, title: String, target: Int, current: Int, unit: String, category: String, dueAt: Long?, status: String, createdAt: Long) =
        q.upsertGoalFromSync(id, title, target.toLong(), current.toLong(), unit, category, dueAt, status, createdAt)

    fun upsertNoteFromSync(id: Long, title: String, body: String, category: String, pinned: Boolean, createdAt: Long, updatedAt: Long) =
        q.upsertNoteFromSync(id, title, body, category, if (pinned) 1L else 0L, createdAt, updatedAt)

    fun upsertSkillFromSync(id: Long, name: String, category: String, level: Int, targetLevel: Int, minutes: Int, lastPracticedAt: Long, createdAt: Long) =
        q.upsertSkillFromSync(id, name, category, level.toLong(), targetLevel.toLong(), minutes.toLong(), lastPracticedAt, createdAt)

    fun upsertExamFromSync(id: Long, subjectId: Long, title: String, at: Long, kind: String) =
        q.upsertExamFromSync(id, subjectId, title, at, kind)

    fun upsertEventFromSync(id: Long, title: String, kind: String, startsAt: Long, endsAt: Long, notes: String) {
        q.insertEventIfMissingFromSync(id, title, kind, startsAt, endsAt, notes)
        q.updateEventFromSync(title, kind, startsAt, endsAt, notes, id)
    }
}
