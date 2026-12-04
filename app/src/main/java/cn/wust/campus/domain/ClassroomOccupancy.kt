package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseWithWeeks

data class RoomSlotStatus(
    val roomName: String,
    val building: String,
    val occupiedBy: String? // null means free in local schedule
)

/**
 * 基于已导入本地课表聚合教室占用与空闲时段（诚实反映武科大学生端无官方空教室查询接口）。
 */
object ClassroomOccupancy {
    fun buildings(courses: List<CourseWithWeeks>): List<String> =
        courses.mapNotNull { extractBuilding(it.course.location) }
            .distinct()
            .sorted()

    fun querySlot(
        courses: List<CourseWithWeeks>,
        building: String?,
        week: Int,
        dayOfWeek: Int,
        startSection: Int,
        endSection: Int
    ): List<RoomSlotStatus> {
        val rooms = courses
            .map { it.course.location.trim() }
            .filter { it.isNotBlank() && it != "未指定" }
            .distinct()
            .filter { building.isNullOrBlank() || extractBuilding(it) == building }
            .sorted()

        return rooms.map { room ->
            val conflict = courses.firstOrNull { cw ->
                cw.course.location.trim() == room &&
                    cw.course.dayOfWeek == dayOfWeek &&
                    week in cw.weekNumbers &&
                    cw.course.startSection <= endSection &&
                    (cw.course.startSection + cw.course.sectionSpan - 1) >= startSection
            }
            RoomSlotStatus(
                roomName = room,
                building = extractBuilding(room) ?: "其他",
                occupiedBy = conflict?.course?.name
            )
        }
    }

    fun extractBuilding(location: String): String? {
        val clean = location.trim()
        if (clean.isBlank() || clean == "未指定") return null
        val match = Regex("""^(教[一二三四五六七八九十\d]+楼?|恒大楼|信息楼|机械楼|外语楼|主楼|实验楼|体育馆|教\d+)""").find(clean)
        if (match != null) return match.value
        val firstToken = clean.split(Regex("""[\s(（-]""")).firstOrNull()?.takeIf { it.isNotBlank() }
        return firstToken?.take(4)
    }
}
