package cn.wust.campus.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CourseTableEntity::class,
        CourseEntity::class,
        CourseWeekEntity::class,
        PeriodTimeEntity::class,
        HolidayRuleEntity::class,
        ScheduleTweakEntity::class,
        GradeEntity::class,
        ExamEntity::class,
        LabCourseEntity::class,
        TaskEntity::class,
        CourseBindingEntity::class,
        RemotePlatformCourseEntity::class,
        PlatformAccountEntity::class,
        AcademicProgressEntity::class,
        LevelExamEntity::class,
        PortalNoticeEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scheduleDao(): ScheduleDao
    abstract fun academicDao(): AcademicDao
    abstract fun todoAndPlatformDao(): TodoAndPlatformDao

    companion object {
        /**
         * v1 -> v2：为 remote_platform_courses 增加跨学期治理与单课忽略字段，
         * 严禁破坏性删库，确保用户课表、手动待办、节假日规则与手动课程关联 100% 留存。
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE remote_platform_courses ADD COLUMN termCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE remote_platform_courses ADD COLUMN isEnded INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE remote_platform_courses ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v2 -> v3：为 courses 增加 displayPriority 字段，支持冲突重叠课程自定义优先展示顺序。
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE courses ADD COLUMN displayPriority INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v3 -> v4：新增主修进度（academic_progress）、等级考试（level_exams）与教务公告（portal_notices）三张离线表，
         * 100% 非破坏性迁移，不触碰已有课表、成绩、待办与绑定数据。
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `academic_progress` (
                        `id` TEXT NOT NULL,
                        `reminderText` TEXT NOT NULL,
                        `termCount` INTEGER NOT NULL,
                        `completedCourseCount` INTEGER NOT NULL,
                        `completedCredits` REAL NOT NULL,
                        `avgTermCredits` REAL NOT NULL,
                        `failedCourseCount` INTEGER NOT NULL,
                        `failedCredits` REAL NOT NULL,
                        `unselectedCourseCount` INTEGER NOT NULL,
                        `unselectedCredits` REAL NOT NULL,
                        `unearnedRequiredCount` INTEGER NOT NULL,
                        `unearnedRequiredCredits` REAL NOT NULL,
                        `creditCategoriesJson` TEXT NOT NULL,
                        `generalCategoriesJson` TEXT NOT NULL,
                        `planCoursesJson` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `level_exams` (
                        `id` TEXT NOT NULL,
                        `examName` TEXT NOT NULL,
                        `writtenScore` TEXT NOT NULL,
                        `labScore` TEXT NOT NULL,
                        `totalScore` TEXT NOT NULL,
                        `writtenLevel` TEXT NOT NULL,
                        `labLevel` TEXT NOT NULL,
                        `totalLevel` TEXT NOT NULL,
                        `examDate` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `portal_notices` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `dateText` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * v4 -> v5：新增调课记录表（schedule_tweaks），持久化单课调课、单周停课与整天调课的来源与回滚快照，
         * 让所有调课支持随时修改与一键无损还原。
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `schedule_tweaks` (
                        `id` TEXT NOT NULL,
                        `tableId` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `originCourseId` TEXT NOT NULL,
                        `tweakedCourseId` TEXT,
                        `courseName` TEXT NOT NULL,
                        `fromWeek` INTEGER NOT NULL,
                        `fromDayOfWeek` INTEGER NOT NULL,
                        `fromStartSection` INTEGER NOT NULL,
                        `fromSectionSpan` INTEGER NOT NULL,
                        `fromLocation` TEXT NOT NULL,
                        `fromTeacher` TEXT NOT NULL,
                        `toWeek` INTEGER,
                        `toDayOfWeek` INTEGER,
                        `toStartSection` INTEGER,
                        `toSectionSpan` INTEGER,
                        `toLocation` TEXT NOT NULL,
                        `toTeacher` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        `snapshotJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`tableId`) REFERENCES `course_tables`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_tweaks_tableId` ON `schedule_tweaks` (`tableId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_schedule_tweaks_tweakedCourseId` ON `schedule_tweaks` (`tweakedCourseId`)")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "wust_campus.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
    }
}
