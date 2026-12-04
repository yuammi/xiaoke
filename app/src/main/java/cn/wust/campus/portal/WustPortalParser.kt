package cn.wust.campus.portal

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 教务只读课表页面纯 Kotlin + Jsoup 解析器。
 * 针对常见 HTML 课表结构提供以下兼容性处理：
 * 1. 完整支持 单周 / 双周 / 任意离散组合周（如 7-8,10-11,13-14,16(周)）及 19+ 周；
 * 2. 同日同课仅合并相邻连续节次，避免跨午休把 1-2 节与 7-8 节错合并为 1-8 节；
 * 3. 解析备注无时间课程、当前教学周、成绩 15 列、双考试表（12 列 + 10 列）及实验预约表。
 */
object WustPortalParser {

    private val blockSplitRegex = Regex("""<br\s*/?>\s*-{5,}\s*<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val lineSplitRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val weekHeaderRegex = Regex("""第\s*(\d+)\s*周\s*/\s*(\d+)\s*周""")
    private val weekOnlyRegex = Regex("""第\s*(\d+)\s*周""")
    private val periodBracketRegex = Regex("""\[([^\]]+)]""")
    private val numberRegex = Regex("""\d+""")

    private val xs0101IdScriptRegex = Regex("""var\s+xs0101id\s*=\s*["']([A-Za-z0-9]{6,20})["']""")
    private val userIdScriptRegex = Regex("""var\s+userid\s*=\s*["']([A-Za-z0-9]{6,20})["']""")
    private val inlineNameRegex = Regex("""(?:学生姓名|姓名)[：:\s]*([\u4e00-\u9fa5·•]{2,15})""")
    private val inlineIdRegex = Regex("""(?:学生编号|学号)[：:\s]*([A-Za-z0-9]{6,20})""")

    fun isLoginPageHtml(html: String): Boolean {
        if (html.isBlank()) return true
        val hasPortalContent = html.contains("kbtable", ignoreCase = true) ||
            html.contains("dataList", ignoreCase = true) ||
            html.contains("pyfakcxdmx", ignoreCase = true) ||
            html.contains("byxf1", ignoreCase = true) ||
            html.contains("middletopdwxxcont", ignoreCase = true)
        if (hasPortalContent) return false
        return html.contains("authserver/login", ignoreCase = true) ||
            html.contains("lyuapServer/login", ignoreCase = true) ||
            html.contains("toSliderCaptcha", ignoreCase = true) ||
            html.contains("auth.wust.edu.cn", ignoreCase = true) ||
            html.contains("atrust.wust.edu.cn", ignoreCase = true) ||
            html.contains("<title>aTrust", ignoreCase = true) ||
            html.contains("window.top.location", ignoreCase = true) ||
            html.contains("top.location.href", ignoreCase = true) ||
            html.contains("location.href='/jsxsd", ignoreCase = true) ||
            html.contains("location.href=\"/jsxsd", ignoreCase = true) ||
            html.contains("LoginToXk", ignoreCase = true) ||
            html.contains("统一身份认证") ||
            html.contains("请先登录") ||
            html.contains("重新登录") ||
            html.contains("登录超时") ||
            html.contains("会话已过期") ||
            html.contains("会话过期") ||
            html.contains("尚未登录")
    }

    fun hasScheduleTable(html: String): Boolean {
        if (html.isBlank()) return false
        return Jsoup.parse(html).selectFirst("#kbtable") != null
    }

    fun hasDataListTable(html: String): Boolean {
        if (html.isBlank()) return false
        return Jsoup.parse(html).selectFirst("table#dataList") != null
    }

    fun hasAcademicProgressTables(html: String): Boolean {
        if (html.isBlank() || isLoginPageHtml(html)) return false
        val doc = Jsoup.parse(html)
        return doc.selectFirst("table#byxf1") != null ||
            doc.selectFirst("table#byxf3") != null ||
            doc.selectFirst("table#pyfakcxdmx") != null
    }

    fun hasLevelExamsTable(html: String): Boolean {
        if (html.isBlank() || isLoginPageHtml(html)) return false
        val doc = Jsoup.parse(html)
        val tbl = doc.selectFirst("table#dataList") ?: return false
        val headerText = normalizeText(tbl.select("tr").take(2).joinToString(" ") { it.text() })
        return headerText.contains("考级课程") || headerText.contains("分数类成绩")
    }

    fun hasLabCoursesTable(html: String): Boolean {
        if (html.isBlank()) return false
        val doc = Jsoup.parse(html)
        return doc.select("table").any { table ->
            val firstRow = table.selectFirst("tr") ?: return@any false
            val headers = buildHeaderMap(firstRow)
            headers.containsKey("课程名称") || headers.containsKey("实验项目名称")
        }
    }

    /**
     * 解析 /jsxsd/framework/xsMain_new.jsp?t1=1 获取当前教学周与总周数。
     * 实测 DOM：<span class="main_text main_color">第13周</span>/22周
     */
    fun parseCurrentWeekInfo(html: String): ParsedTermWeekInfo? {
        val text = normalizeText(Jsoup.parse(html).text())
        weekHeaderRegex.find(text)?.let { m ->
            val cur = m.groupValues[1].toIntOrNull()
            val total = m.groupValues[2].toIntOrNull()
            if (cur != null && total != null && cur >= 1 && total >= cur) {
                return ParsedTermWeekInfo(cur, total)
            }
        }
        weekOnlyRegex.find(text)?.let { m ->
            val cur = m.groupValues[1].toIntOrNull()
            if (cur != null && cur >= 1) {
                return ParsedTermWeekInfo(cur, maxOf(cur, 20))
            }
        }
        return null
    }

    /**
     * 解析学生姓名与学号（优先取 xsMain_new.jsp 的 .middletopdwxxtit / .middletopdwxxcont，兜底提取 xskb_list.do 的 xs0101id）。
     */
    fun parseStudentProfile(
        mainNewHtml: String?,
        scheduleHtml: String? = null
    ): ParsedStudentProfile? {
        var name = ""
        var studentId = ""

        if (!mainNewHtml.isNullOrBlank() && !isLoginPageHtml(mainNewHtml)) {
            val doc = Jsoup.parse(mainNewHtml)
            for (tit in doc.select(".middletopdwxxtit")) {
                val label = normalizeText(tit.text())
                val value = tit.nextElementSibling()?.text()?.let(::normalizeText).orEmpty()
                if (value.isBlank()) continue
                when {
                    label.contains("学生姓名") || label.startsWith("姓名") -> if (name.isBlank()) name = value
                    label.contains("学生编号") || label.startsWith("学号") -> if (studentId.isBlank()) studentId = value
                }
            }
            if (name.isBlank() || studentId.isBlank()) {
                val bodyText = normalizeText(doc.text())
                if (name.isBlank()) {
                    name = inlineNameRegex.find(bodyText)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                }
                if (studentId.isBlank()) {
                    studentId = inlineIdRegex.find(bodyText)?.groupValues?.getOrNull(1)?.trim()
                        ?: userIdScriptRegex.find(mainNewHtml)?.groupValues?.getOrNull(1)?.trim()
                        ?: ""
                }
            }
        }

        if (studentId.isBlank() && !scheduleHtml.isNullOrBlank() && !isLoginPageHtml(scheduleHtml)) {
            studentId = xs0101IdScriptRegex.find(scheduleHtml)?.groupValues?.getOrNull(1)?.trim()
                ?: userIdScriptRegex.find(scheduleHtml)?.groupValues?.getOrNull(1)?.trim()
                ?: ""
        }

        return if (name.isNotBlank() || studentId.isNotBlank()) {
            ParsedStudentProfile(name = name, studentId = studentId)
        } else {
            null
        }
    }

    /**
     * 解析 /jsxsd/xskb/xskb_list.do 完整学期课表 HTML。
     */
    fun parseSchedule(html: String): ParsedWustSchedule {
        val doc = Jsoup.parse(html)
        val termOptions = doc.select("select#xnxq01id option").map { normalizeText(it.attr("value").ifBlank { it.text() }) }
            .filter { it.isNotBlank() }
        val selectedTerm = doc.selectFirst("select#xnxq01id option[selected]")?.attr("value")
            ?.ifBlank { null }
            ?: termOptions.firstOrNull()
            ?: ""

        val timeModes = doc.select("select#kbjcmsid option").mapNotNull { opt ->
            val value = opt.attr("value").trim()
            val label = normalizeText(opt.text())
            if (value.isNotBlank()) value to label else null
        }

        val table = doc.selectFirst("#kbtable")
            ?: return ParsedWustSchedule(selectedTerm, termOptions, timeModes, emptyList(), emptyList())

        val rawCourses = mutableListOf<ParsedWustCourse>()
        for (div in table.select("div.kbcontent")) {
            val idParts = div.id().split("-")
            val weekday = if (idParts.size >= 2) idParts[idParts.size - 2].toIntOrNull() else null
            if (weekday == null || weekday !in 1..7) continue

            val inner = div.html().trim()
            if (inner.isBlank() || normalizeText(div.text()).isBlank()) continue

            val blocks = blockSplitRegex.split(inner)
            for (blockHtml in blocks) {
                val parsed = parseCourseBlock(blockHtml, weekday)
                if (parsed != null) rawCourses.add(parsed)
            }
        }

        val merged = mergeContiguousCourses(rawCourses)
        val remarks = parseRemarkRow(table)

        return ParsedWustSchedule(
            selectedTerm = selectedTerm,
            availableTerms = termOptions,
            timeModeOptions = timeModes,
            courses = merged,
            remarkCourses = remarks
        )
    }

    fun parseCourseBlock(blockHtml: String, weekday: Int): ParsedWustCourse? {
        val fragment = Jsoup.parseBodyFragment(blockHtml).body()
        if (normalizeText(fragment.text()).isBlank()) return null

        val fieldMap = mutableMapOf<String, String>()
        for (font in fragment.select("font[title]")) {
            val title = normalizeText(font.attr("title"))
            val text = normalizeText(font.text())
            if (title.isNotBlank() && text.isNotBlank()) {
                fieldMap[title] = text
            }
        }

        val rawLines = lineSplitRegex.split(blockHtml)
            .map { normalizeText(Jsoup.parseBodyFragment(it).text()) }
            .filter { it.isNotBlank() && !it.all { ch -> ch == '-' || ch == '—' } }

        val name = rawLines.firstOrNull() ?: return null
        val weekPeriod = fieldMap["周次(节次)"] ?: return null
        val periods = parsePeriods(weekPeriod)
        if (periods.isEmpty()) return null

        val weekPart = weekPeriod.substringBefore("[")
        val weeks = parseWeeks(weekPart)
        if (weeks.isEmpty()) return null

        return ParsedWustCourse(
            name = name,
            teacher = fieldMap["老师"].orEmpty(),
            className = fieldMap["课堂名称"].orEmpty(),
            location = fieldMap["教室"]?.ifBlank { "未指定" } ?: "未指定",
            dayOfWeek = weekday,
            startSection = periods.first(),
            endSection = periods.last(),
            weeks = weeks
        )
    }

    /**
     * 解析周次字符串，支持：
     * - "1-16(周)" -> [1..16]
     * - "10(周)" -> [10]
     * - "7-8,10-11,13-14,16(周)" -> [7,8,10,11,13,14,16]
     * - "1-15(单周)" / "1-15单周" -> [1,3,5,7,9,11,13,15]
     * - "2-16(双周)" / "4-14双周" -> [2,4,6,8,10,12,14,16]
     * - 混合段 "1-5(单周),8-10(周)" -> [1,3,5,8,9,10]
     */
    fun parseWeeks(raw: String): List<Int> {
        val cleaned = normalizeText(raw)
        if (cleaned.isBlank()) return emptyList()

        val globalOdd = cleaned.contains("单周") || cleaned.contains("(单)") || cleaned.contains("（单）")
        val globalEven = cleaned.contains("双周") || cleaned.contains("(双)") || cleaned.contains("（双）")

        val result = sortedSetOf<Int>()
        for (segmentRaw in cleaned.split(",", "，", "、")) {
            val seg = segmentRaw.trim()
            if (seg.isBlank()) continue
            val segOdd = seg.contains("单") || (globalOdd && !seg.contains("双"))
            val segEven = seg.contains("双") || (globalEven && !seg.contains("单"))

            val stripped = seg
                .replace(Regex("""[（(]?(?:单周|双周|周|单|双)[)）]?"""), "")
                .trim()
            if (stripped.isBlank()) continue

            val rangeParts = stripped.split("-", "~", "至").mapNotNull { it.trim().toIntOrNull() }
            if (rangeParts.isEmpty()) continue
            val start = rangeParts[0]
            val end = if (rangeParts.size >= 2) rangeParts[1] else start
            if (start < 1 || end < start) continue

            for (w in start..end) {
                if (segOdd && w % 2 == 0) continue
                if (segEven && w % 2 != 0) continue
                result.add(w)
            }
        }
        return result.toList()
    }

    /**
     * 解析节次字符串，支持：
     * - "[01-02节]" -> [1, 2]
     * - "[12节]" -> [12]
     * - "[05-06-07-08节]" -> [5, 6, 7, 8]
     */
    fun parsePeriods(raw: String): List<Int> {
        val bracket = periodBracketRegex.find(normalizeText(raw))?.groupValues?.get(1) ?: return emptyList()
        val nums = numberRegex.findAll(bracket).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..16 }.toList()
        if (nums.isEmpty()) return emptyList()
        val start = nums.min()
        val end = nums.max()
        return (start..end).toList()
    }

    /**
     * 仅合并同课名、同教师、同地点、同星期、同周次且「相邻连续」或重叠的节次。
     * 若同一门课同日在 1-2 节与 7-8 节各上一次，保持为两条独立课程，绝不错误合并为 1-8 节。
     */
    fun mergeContiguousCourses(courses: List<ParsedWustCourse>): List<ParsedWustCourse> {
        if (courses.size <= 1) return courses
        val groups = courses.groupBy { c ->
            listOf(c.name, c.teacher, c.location, c.dayOfWeek.toString(), c.weeks.joinToString(","))
        }
        val merged = mutableListOf<ParsedWustCourse>()
        for ((_, group) in groups) {
            val sorted = group.sortedWith(compareBy<ParsedWustCourse> { it.startSection }.thenBy { it.endSection })
            var current = sorted[0]
            for (i in 1 until sorted.size) {
                val next = sorted[i]
                if (next.startSection <= current.endSection + 1) {
                    current = current.copy(
                        startSection = minOf(current.startSection, next.startSection),
                        endSection = maxOf(current.endSection, next.endSection)
                    )
                } else {
                    merged.add(current)
                    current = next
                }
            }
            merged.add(current)
        }
        return merged.sortedWith(
            compareBy<ParsedWustCourse> { it.dayOfWeek }
                .thenBy { it.startSection }
                .thenBy { it.name }
        )
    }

    private fun parseRemarkRow(table: Element): List<String> {
        val remarkRow = table.select("tr").firstOrNull { tr ->
            tr.selectFirst("th")?.text()?.contains("备注") == true
        } ?: return emptyList()
        val td = remarkRow.selectFirst("td") ?: return emptyList()
        return lineSplitRegex.split(td.html())
            .map { normalizeText(Jsoup.parseBodyFragment(it).text()) }
            .filter { it.isNotBlank() }
    }

    /**
     * 解析 /jsxsd/kscj/cjcx_list 15 列成绩表。
     */
    fun parseGrades(html: String): List<ParsedGrade> {
        val doc = Jsoup.parse(html)
        val table = doc.selectFirst("table#dataList") ?: return emptyList()
        val rows = table.select("tr")
        if (rows.size < 2) return emptyList()

        val headerIndex = buildHeaderMap(rows[0])
        val result = mutableListOf<ParsedGrade>()
        for (i in 1 until rows.size) {
            val tds = rows[i].select("td")
            if (tds.size < 6) continue
            fun col(vararg names: String): String {
                val idx = names.firstNotNullOfOrNull { headerIndex[it] } ?: return ""
                return tds.getOrNull(idx)?.text()?.let(::normalizeText).orEmpty()
            }
            val courseName = col("课程名称")
            if (courseName.isBlank()) continue
            result.add(
                ParsedGrade(
                    term = col("开课学期", "学年学期"),
                    courseCode = col("课程编号"),
                    courseName = courseName,
                    groupName = col("分组名"),
                    score = col("成绩"),
                    scoreFlag = col("成绩标识"),
                    credit = col("学分").toDoubleOrNull() ?: 0.0,
                    totalHours = col("总学时"),
                    gradePoint = col("绩点").toDoubleOrNull() ?: 0.0,
                    retakeTerm = col("补重学期"),
                    assessmentMode = col("考核方式"),
                    examNature = col("考试性质"),
                    courseNature = col("课程性质"),
                    generalCategory = col("通选课类别")
                )
            )
        }
        return result
    }

    fun computeGpaSummary(grades: List<ParsedGrade>): GpaSummary {
        var totalCredits = 0.0
        var weightedGp = 0.0
        var scoreCredits = 0.0
        var weightedScore = 0.0
        for (g in grades) {
            if (g.credit <= 0.0) continue
            totalCredits += g.credit
            weightedGp += g.credit * g.gradePoint
            val numericScore = parseNumericScore(g.score)
            if (numericScore != null) {
                scoreCredits += g.credit
                weightedScore += g.credit * numericScore
            }
        }
        return GpaSummary(
            totalCredits = totalCredits,
            weightedAverageScore = if (scoreCredits > 0) weightedScore / scoreCredits else 0.0,
            weightedGpa = if (totalCredits > 0) weightedGp / totalCredits else 0.0
        )
    }

    private fun parseNumericScore(score: String): Double? {
        score.toDoubleOrNull()?.let { return it }
        return when (score.trim().uppercase(java.util.Locale.ROOT)) {
            "优秀", "优", "A+", "A" -> 95.0
            "A-" -> 87.0
            "良好", "良", "B+" -> 83.0
            "B" -> 79.0
            "B-" -> 76.0
            "中等", "中", "C+" -> 73.0
            "C" -> 69.0
            "C-" -> 66.0
            "及格", "合格", "D+", "D" -> 63.0
            "不及格", "不合格", "F" -> 50.0
            else -> null
        }
    }

    /**
     * 解析 /jsxsd/xsks/xsksap_list（实测含 12 列常规考试表和 10 列附加表两张 table#dataList）。
     */
    fun parseExams(html: String): List<ParsedExam> {
        val doc = Jsoup.parse(html)
        val tables = doc.select("table#dataList")
        val exams = mutableListOf<ParsedExam>()
        val seenKeys = mutableSetOf<String>()

        for (table in tables) {
            val rows = table.select("tr")
            if (rows.size < 2) continue
            val headerIndex = buildHeaderMap(rows[0])
            val minCols = minOf(headerIndex.size, 8)
            for (i in 1 until rows.size) {
                val tds = rows[i].select("td")
                if (tds.size < minCols) continue
                fun col(vararg names: String): String {
                    val idx = names.firstNotNullOfOrNull { headerIndex[it] } ?: return ""
                    return tds.getOrNull(idx)?.text()?.let(::normalizeText).orEmpty()
                }
                val courseName = col("课程名称")
                if (courseName.isBlank()) continue
                val exam = ParsedExam(
                    term = col("学年学期"),
                    courseCode = col("课程编号"),
                    courseName = courseName,
                    sessionName = col("考试场次"),
                    weekText = col("周次"),
                    weekdayText = col("星期"),
                    sectionText = col("节次"),
                    timeText = col("时间"),
                    seatNumber = col("座位号"),
                    room = col("场地", "考场"),
                    campus = col("校区")
                )
                val dedupeKey = "${exam.term}|${exam.courseCode}|${exam.courseName}|${exam.timeText}|${exam.room}"
                if (seenKeys.add(dedupeKey)) {
                    exams.add(exam)
                }
            }
        }
        return exams
    }

    /**
     * 解析 /jsxsd/syjx/findSyYyKc.do（预约实验）与 findSyKfYyKc.do（开放实验）。
     */
    fun parseLabCourses(html: String, category: String = "booked"): List<ParsedLabCourse> {
        val doc = Jsoup.parse(html)
        val tables = doc.select("table")
        val out = mutableListOf<ParsedLabCourse>()

        for (table in tables) {
            val rows = table.select("tr")
            if (rows.size < 2) continue
            val headerIndex = buildHeaderMap(rows[0])
            if (!headerIndex.containsKey("课程名称") && !headerIndex.containsKey("实验项目名称")) continue

            for (i in 1 until rows.size) {
                val tds = rows[i].select("td")
                if (tds.size < headerIndex.size - 1) continue
                fun col(vararg names: String): String {
                    val idx = names.firstNotNullOfOrNull { headerIndex[it] } ?: return ""
                    return tds.getOrNull(idx)?.text()?.let(::normalizeText).orEmpty()
                }
                val name = col("课程名称", "实验项目名称")
                if (name.isBlank()) continue
                out.add(
                    ParsedLabCourse(
                        code = col("课程编号", "项目编号"),
                        name = name,
                        teacher = col("授课教师", "负责教师"),
                        scheduleText = col("上课时间", "项目类型"),
                        labRoom = col("承担实验室"),
                        hours = col("学时", "计划学时"),
                        credit = col("学分"),
                        category = category
                    )
                )
            }
        }
        return out
    }

    /**
     * 解析 /jsxsd/xxwcqk/xxwcqk_idxOnzh.do（主修进度 / 学分完成情况）：
     * - #xdtx：修读提醒
     * - #byxf3：课程统计（已修/不及格/未选/必修未获）
     * - #byxf1：毕业学分完成情况（含第二课堂、创新创业汇总）
     * - #byxf2：通识选修类别学分
     * - #pyfakcxdmx：培养方案课程修读明细
     */
    fun parseAcademicProgress(html: String): ParsedAcademicProgress {
        val doc = Jsoup.parse(html)

        val reminderText = doc.selectFirst("table#xdtx")
            ?.text()
            ?.let(::normalizeText)
            ?.removePrefix("修读提醒:")
            ?.removePrefix("修读提醒：")
            ?.trim()
            .orEmpty()

        val creditCategories = doc.selectFirst("table#byxf1")
            ?.select("tr")
            ?.drop(1)
            ?.mapNotNull { tr ->
                val tds = tr.select("td")
                if (tds.size < 4) return@mapNotNull null
                val nature = normalizeText(tds[0].text())
                if (nature.isBlank() || nature.contains("未查询")) return@mapNotNull null
                ParsedCreditRequirement(
                    nature = nature,
                    attribute = normalizeText(tds[1].text()),
                    requiredCredits = normalizeText(tds[2].text()).toDoubleOrNull() ?: 0.0,
                    earnedCredits = normalizeText(tds[3].text()).toDoubleOrNull() ?: 0.0
                )
            }
            .orEmpty()

        val generalCategories = doc.selectFirst("table#byxf2")
            ?.select("tr")
            ?.drop(1)
            ?.mapNotNull { tr ->
                val tds = tr.select("td")
                if (tds.size < 3) return@mapNotNull null
                val cat = normalizeText(tds[0].text())
                if (cat.isBlank() || cat.contains("未查询")) return@mapNotNull null
                ParsedGeneralCategoryCredit(
                    category = cat,
                    requiredCredits = normalizeText(tds[1].text()).toDoubleOrNull() ?: 0.0,
                    earnedCredits = normalizeText(tds[2].text()).toDoubleOrNull() ?: 0.0
                )
            }
            .orEmpty()

        val planCourses = doc.selectFirst("table#pyfakcxdmx")?.let { tbl ->
            val rows = tbl.select("tr")
            if (rows.size < 2) {
                emptyList()
            } else {
                val headers = buildHeaderMap(rows[0])
                rows.drop(1).mapNotNull { tr ->
                    val tds = tr.select("td")
                    if (tds.size < 5) return@mapNotNull null
                    fun col(vararg names: String): String {
                        val idx = names.firstNotNullOfOrNull { headers[it] } ?: return ""
                        return normalizeText(tds.getOrNull(idx)?.text())
                    }
                    val name = col("课程名称")
                    if (name.isBlank() || name.contains("未查询")) return@mapNotNull null
                    val statusText = col("状态")
                    val statusKind = when {
                        statusText.contains("不及格") || statusText.contains("未通过") -> PlanCourseStatus.FAILED
                        statusText.contains("已修") || statusText.contains("通过") || statusText.contains("免修") -> PlanCourseStatus.COMPLETED
                        statusText.contains("正在修读") || statusText.contains("修读中") -> PlanCourseStatus.IN_PROGRESS
                        else -> PlanCourseStatus.UNEARNED
                    }
                    ParsedPlanCourse(
                        term = col("学期"),
                        courseCode = col("课程编码", "课程编号"),
                        courseName = name,
                        credits = col("课程学分", "学分").toDoubleOrNull() ?: 0.0,
                        courseNature = col("课程性质"),
                        courseAttribute = col("课程属性"),
                        statusText = statusText,
                        statusKind = statusKind
                    )
                }
            }
        }.orEmpty()

        val summary = doc.selectFirst("table#byxf3")?.let { tbl ->
            val rows = tbl.select("tr")
            if (rows.size < 2) {
                ParsedProgressSummary()
            } else {
                val headers = buildHeaderMap(rows[0])
                val tds = rows[1].select("td")
                fun rawCol(vararg names: String): String {
                    val idx = names.firstNotNullOfOrNull { headers[it] } ?: return ""
                    return normalizeText(tds.getOrNull(idx)?.text())
                }
                fun intCol(vararg names: String): Int? = rawCol(*names).toIntOrNull()
                fun dblCol(vararg names: String): Double? = rawCol(*names).toDoubleOrNull()

                val completedPlan = planCourses.filter { it.statusKind == PlanCourseStatus.COMPLETED }
                val failedPlan = planCourses.filter { it.statusKind == PlanCourseStatus.FAILED }
                val unearnedRequiredPlan = planCourses.filter {
                    it.statusKind == PlanCourseStatus.UNEARNED && it.courseAttribute.contains("必修")
                }
                val fallbackEarnedCredits = creditCategories
                    .sumOf { it.earnedCredits }
                    .takeIf { it > 0.0 }
                    ?: completedPlan.sumOf { it.credits }

                ParsedProgressSummary(
                    termCount = intCol("学期数") ?: 0,
                    completedCourseCount = intCol("已修门数") ?: completedPlan.size,
                    completedCredits = dblCol("已修学分") ?: fallbackEarnedCredits,
                    avgTermCredits = dblCol("学期平均学分") ?: 0.0,
                    failedCourseCount = intCol("不及格门数") ?: failedPlan.size,
                    failedCredits = dblCol("不及格学分") ?: failedPlan.sumOf { it.credits },
                    unselectedCourseCount = intCol("未选门数") ?: 0,
                    unselectedCredits = dblCol("未选学分") ?: 0.0,
                    unearnedRequiredCount = intCol("必修未获学分门数") ?: unearnedRequiredPlan.size,
                    unearnedRequiredCredits = dblCol("必修未获学分") ?: unearnedRequiredPlan.sumOf { it.credits }
                )
            }
        } ?: ParsedProgressSummary()

        return ParsedAcademicProgress(
            reminderText = reminderText,
            summary = summary,
            creditCategories = creditCategories,
            generalCategories = generalCategories,
            planCourses = planCourses
        )
    }

    /**
     * 解析 /jsxsd/kscj/djkscj_list（等级考试成绩，含 2 行合并表头，空态为 colspan="9"「未查询到数据」）。
     */
    fun parseLevelExams(html: String): List<ParsedLevelExam> {
        val doc = Jsoup.parse(html)
        val table = doc.selectFirst("table#dataList") ?: return emptyList()
        val rows = table.select("tr")
        if (rows.size < 3) return emptyList()

        val out = mutableListOf<ParsedLevelExam>()
        for (i in 2 until rows.size) {
            val tds = rows[i].select("td")
            if (tds.size < 8) continue
            val name = normalizeText(tds.getOrNull(1)?.text())
            if (name.isBlank() || name.contains("未查询") || name.contains("暂无")) continue
            out += ParsedLevelExam(
                examName = name,
                writtenScore = normalizeText(tds.getOrNull(2)?.text()),
                labScore = normalizeText(tds.getOrNull(3)?.text()),
                totalScore = normalizeText(tds.getOrNull(4)?.text()),
                writtenLevel = normalizeText(tds.getOrNull(5)?.text()),
                labLevel = normalizeText(tds.getOrNull(6)?.text()),
                totalLevel = normalizeText(tds.getOrNull(7)?.text()),
                examDate = normalizeText(tds.getOrNull(8)?.text())
            )
        }
        return out
    }

    /**
     * 解析 /jsxsd/framework/main_index_loadxyxxgg.jsp 与 main_index_loadtzgg.jsp（教务/学业公告）。
     */
    fun parsePortalNotices(html: String, category: String): List<ParsedPortalNotice> {
        val doc = Jsoup.parse(html)
        val out = mutableListOf<ParsedPortalNotice>()
        val items = doc.select("li.list-group-item")
        val dateRegex = Regex("""\d{4}-\d{2}-\d{2}""")
        val onclickIdRegex = Regex("""['"]([A-Za-z0-9_-]{3,})['"]""")

        items.forEachIndexed { idx, li ->
            val anchor = li.selectFirst("a")
            val title = normalizeText(anchor?.text()).ifBlank { normalizeText(anchor?.attr("title")) }
                .ifBlank { normalizeText(li.attr("title")) }
            if (title.isBlank()) return@forEachIndexed
            val liTitle = normalizeText(li.attr("title"))
            val detail = if (liTitle.isNotBlank() && liTitle != title) liTitle else ""
            val dateText = dateRegex.find(normalizeText(li.text()))?.value.orEmpty()
            val rawOnclick = anchor?.attr("onclick").orEmpty()
            val extractedId = onclickIdRegex.find(rawOnclick)?.groupValues?.getOrNull(1)
            val id = if (!extractedId.isNullOrBlank()) {
                "notice_${category}_$extractedId"
            } else {
                "notice_${category}_${title.hashCode()}_$idx"
            }
            out += ParsedPortalNotice(
                id = id,
                title = title,
                category = category,
                dateText = dateText,
                detail = detail
            )
        }
        return out
    }

    private fun buildHeaderMap(headerRow: Element): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        headerRow.select("th, td").forEachIndexed { index, el ->
            val key = normalizeText(el.text())
            if (key.isNotBlank() && !map.containsKey(key)) {
                map[key] = index
            }
        }
        return map
    }

    fun normalizeText(value: String?): String =
        (value ?: "")
            .replace(Regex("""(?i)&nbsp;?"""), " ")
            .replace('\u00A0', ' ')
            .replace('\u3000', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
}
