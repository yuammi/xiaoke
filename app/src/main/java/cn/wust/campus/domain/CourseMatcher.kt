package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseBindingEntity
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.RemotePlatformCourseEntity

/**
 * 本地教务课程与学业平台课程自动匹配器。
 * 规则：绝不覆盖用户手动修改过的关联（isManual = true）。
 */
object CourseMatcher {
    private val noisePattern = Regex("""[（(【\[].*?[）)】\]]|\s+|课程|通识|原理|导论|基础|实践|实验班|理论课|上机|讨论班|[A-Za-z]类|\d{2,4}秋|\d{2,4}春""")

    fun normalizeName(name: String): String =
        name.trim()
            .lowercase()
            .replace(noisePattern, "")
            .replace(Regex("""[^\u4e00-\u9fffa-z0-9]"""), "")

    fun similarityScore(localName: String, remoteName: String): Double {
        val a = normalizeName(localName)
        val b = normalizeName(remoteName)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.contains(b) || b.contains(a)) {
            val ratio = minOf(a.length, b.length).toDouble() / maxOf(a.length, b.length).toDouble()
            return 0.72 + ratio * 0.25
        }
        val common = a.toSet().intersect(b.toSet()).size
        val union = a.toSet().union(b.toSet()).size
        return if (union == 0) 0.0 else common.toDouble() / union.toDouble()
    }

    fun matchUnboundRemoteCourses(
        localCourses: List<CourseEntity>,
        remoteCourses: List<RemotePlatformCourseEntity>,
        existingBindings: List<CourseBindingEntity>,
        minScore: Double = 0.55
    ): List<CourseBindingEntity> {
        val alreadyBoundRemoteIds = existingBindings.map { it.remoteCourseId }.toSet()
        val newBindings = mutableListOf<CourseBindingEntity>()

        for (remote in remoteCourses) {
            if (remote.id in alreadyBoundRemoteIds) continue
            val best = localCourses
                .map { local -> local to similarityScore(local.name, remote.remoteName) }
                .maxByOrNull { it.second }
            if (best != null && best.second >= minScore) {
                newBindings.add(
                    CourseBindingEntity(
                        id = "auto_${best.first.id}_${remote.id}",
                        courseId = best.first.id,
                        source = remote.source,
                        remoteCourseId = remote.id,
                        remoteCourseName = remote.remoteName,
                        isManual = false
                    )
                )
            }
        }
        return newBindings
    }
}
