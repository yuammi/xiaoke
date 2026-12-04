package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.ScheduleTweakEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class HolidayRuleGroup(
    val key: String,
    val name: String,
    val type: String, // "rest" | "makeup"
    val startDate: String,
    val endDate: String,
    val dayCount: Int,
    val sourceDayOfWeek: Int? = null,
    val ruleIds: List<String>,
    val weekSpanLabel: String = ""
)

object HolidayRangeGrouper {
    private const val MAX_RANGE_DAYS = 60L

    fun deterministicRestId(date: LocalDate): String = "h_date_$date"

    /**
     * 将连续放假起止日期展开为按天存储的 `HolidayRuleEntity` 列表（兼容现有日程/小组件/备份契约，无需升库），
     * 并使用确定性日期主键避免重复添加同一天产生脏数据。
     */
    fun expandRestRange(
        startDate: LocalDate,
        endDate: LocalDate,
        name: String
    ): List<HolidayRuleEntity> {
        val s = minOf(startDate, endDate)
        val e = maxOf(startDate, endDate)
        val span = ChronoUnit.DAYS.between(s, e).coerceAtMost(MAX_RANGE_DAYS)
        val cleanName = name.trim().ifBlank { "放假停课" }
        return (0L..span).map { offset ->
            val d = s.plusDays(offset)
            HolidayRuleEntity(
                id = deterministicRestId(d),
                date = d.toString(),
                type = "rest",
                name = cleanName,
                sourceDayOfWeek = null
            )
        }
    }

    /**
     * 将单日 `HolidayRuleEntity` 列表按「同名且日期连续的放假停课」自动聚合成区间卡片，
     * 让 10 天国庆长假在设置页显示为 1 张清爽区间卡，支持一键整段编辑与删除。
     */
    fun groupRules(
        rules: List<HolidayRuleEntity>,
        semesterStartDate: String? = null,
        totalWeeks: Int = 20
    ): List<HolidayRuleGroup> {
        if (rules.isEmpty()) return emptyList()
        // 同一日期若有历史重复记录，保留最后一条
        val deduped = rules
            .filter { runCatching { LocalDate.parse(it.date) }.isSuccess }
            .associateBy { "${it.date}|${it.type}" }
            .values
            .sortedBy { it.date }

        val result = mutableListOf<HolidayRuleGroup>()
        var i = 0
        while (i < deduped.size) {
            val first = deduped[i]
            val firstDate = LocalDate.parse(first.date)
            if (first.type != "rest") {
                val wk = ScheduleDateUtils.dateToWeekAndDay(semesterStartDate, totalWeeks, firstDate)?.first
                result += HolidayRuleGroup(
                    key = first.id,
                    name = first.name.ifBlank { "调休补课" },
                    type = first.type,
                    startDate = first.date,
                    endDate = first.date,
                    dayCount = 1,
                    sourceDayOfWeek = first.sourceDayOfWeek,
                    ruleIds = listOf(first.id),
                    weekSpanLabel = wk?.let { "第 $it 周" }.orEmpty()
                )
                i++
                continue
            }

            val cleanName = first.name.trim().ifBlank { "放假停课" }
            val ids = mutableListOf(first.id)
            var lastDate = firstDate
            var j = i + 1
            while (j < deduped.size) {
                val next = deduped[j]
                val nextDate = LocalDate.parse(next.date)
                val nextName = next.name.trim().ifBlank { "放假停课" }
                if (next.type == "rest" && nextName == cleanName && nextDate == lastDate.plusDays(1)) {
                    ids += next.id
                    lastDate = nextDate
                    j++
                } else {
                    break
                }
            }

            val startWeek = ScheduleDateUtils.dateToWeekAndDay(semesterStartDate, totalWeeks, firstDate)?.first
            val endWeek = ScheduleDateUtils.dateToWeekAndDay(semesterStartDate, totalWeeks, lastDate)?.first
            val weekSpan = when {
                startWeek != null && endWeek != null && startWeek == endWeek -> "第 $startWeek 周"
                startWeek != null && endWeek != null -> "第 $startWeek–$endWeek 周"
                startWeek != null -> "第 $startWeek 周起"
                else -> ""
            }

            result += HolidayRuleGroup(
                key = "${first.date}_${lastDate}_$cleanName",
                name = cleanName,
                type = "rest",
                startDate = firstDate.toString(),
                endDate = lastDate.toString(),
                dayCount = ids.size,
                sourceDayOfWeek = null,
                ruleIds = ids,
                weekSpanLabel = weekSpan
            )
            i = j
        }
        return result
    }
}

data class ParsedRestRange(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val name: String,
    val dayCount: Int,
    val weekSpanLabel: String
)

data class ParsedMakeupPlan(
    val fromDate: LocalDate,
    val toDate: LocalDate,
    val fromWeek: Int?,
    val fromDayOfWeek: Int?,
    val toWeek: Int?,
    val toDayOfWeek: Int?,
    val fromLabel: String,
    val toLabel: String,
    val sourceCourseNames: List<String>,
    val targetExistingCourseNames: List<String>,
    val alreadyApplied: Boolean,
    val isActionable: Boolean,
    val statusNote: String
)

data class ParsedHolidayNoticeResult(
    val restRanges: List<ParsedRestRange>,
    val makeups: List<ParsedMakeupPlan>
) {
    val isEmpty: Boolean
        get() = restRanges.isEmpty() && makeups.isEmpty()

    val totalRestDays: Int
        get() = restRanges.sumOf { it.dayCount }
}

/**
 * 纯本地离线「学校放假调休通知」解析器（零网络请求、零隐私外发）：
 * 支持解析高校通知中常见的：
 * - 单日与连续多日放假/停课区间（自动排除“上班、上课”及补课目标日）；
 * - 跨周调休补课映射（「A 补原 B 的课程」「A 上 B 的课」「原 B 课程调至 A」及「第X周星期Y」写法）；
 * - 结合当前课表自动核算出每组补课实际涉及几门课，原日无课时自动标记跳过，避免误删周末网课。
 */
object HolidayNoticeParser {
    private val EXPLICIT_YEAR_REGEX = Regex("""(20\d{2})\s*年""")
    private val UNWRAP_WEEK_DATE_REGEX = Regex(
        """(?:第\s*\d+\s*周\s*)?(?:星期|周|礼拜)[一二三四五六日天]\s*[（(]\s*((?:20\d{2}\s*年\s*)?\d{1,2}\s*月\s*\d{1,2}\s*[日号])\s*[）)]"""
    )
    private val STRIP_PAREN_WEEKDAY_REGEX = Regex(
        """[（(]\s*(?:第\s*\d+\s*周\s*)?(?:星期|周|礼拜)?[一二三四五六日天][^）)\n]{0,10}[）)]"""
    )
    private val WEEK_AND_DOW_REGEX = Regex(
        """第\s*(\d{1,2})\s*周\s*(?:星期|周|礼拜)([一二三四五六日天])"""
    )
    private val SAME_MONTH_SHORT_RANGE_REGEX = Regex(
        """((?:20\d{2}\s*年\s*)?)(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]?\s*(?:至|到|-)\s*(\d{1,2})\s*[日号]"""
    )
    private val FULL_DATE_REGEX = Regex(
        """(?:(20\d{2})\s*年\s*)?(\d{1,2})\s*月\s*(\d{1,2})\s*[日号]"""
    )
    private val TOKEN_RANGE_REGEX = Regex(
        """«(\d{4}-\d{2}-\d{2})»\s*(?:至|到|-)\s*«(\d{4}-\d{2}-\d{2})»"""
    )
    private val SINGLE_TOKEN_REGEX = Regex("""«(\d{4}-\d{2}-\d{2})»""")

    // 「9月20日补原10月6日的课程」/「4月26日上5月4日的课」/「9月20日按10月6日课表上课」
    private val MAKEUP_TARGET_FIRST_REGEX = Regex(
        """«(\d{4}-\d{2}-\d{2})»\s*(?:补上?|改上|上|按)\s*(?:原定?|原)?\s*«(\d{4}-\d{2}-\d{2})»(?:\s*的?\s*(?:教学安排|课表|课程|课))?(?:\s*(?:执行|上课))?"""
    )

    // 「原10月6日的课程调至9月20日」
    private val MAKEUP_SOURCE_FIRST_REGEX = Regex(
        """(?:原定?|原)?\s*«(\d{4}-\d{2}-\d{2})»\s*(?:的?\s*(?:教学安排|课表|课程|课))?\s*(?:调休?至|调整?(?:至|到)|改(?:至|到)|移(?:至|到)|调到)\s*«(\d{4}-\d{2}-\d{2})»"""
    )

    private val CLAUSE_ACTION_VERB_REGEX = Regex("""(放假|停课|休假|公休|上班|上课|调休)""")
    private val FESTIVAL_NAMES = listOf(
        "中秋节" to "中秋节",
        "国庆节" to "国庆节",
        "五一劳动节" to "劳动节",
        "国际劳动节" to "劳动节",
        "劳动节" to "劳动节",
        "五一" to "五一",
        "端午节" to "端午节",
        "清明节" to "清明节",
        "元旦" to "元旦",
        "春节" to "春节",
        "校运动会" to "运动会",
        "运动会" to "运动会",
        "中秋" to "中秋节",
        "国庆" to "国庆节",
        "端午" to "端午节",
        "清明" to "清明节"
    )

    private fun chineseDowToInt(ch: String): Int = when (ch) {
        "一" -> 1
        "二" -> 2
        "三" -> 3
        "四" -> 4
        "五" -> 5
        "六" -> 6
        else -> 7
    }

    private fun normalizeFullwidth(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            when (c) {
                in '０'..'９' -> sb.append('0' + (c - '０'))
                '～', '~', '—', '–', '－', '至' -> sb.append(if (c == '至') '至' else '-')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun detectFestivalName(text: String): String? =
        FESTIVAL_NAMES.firstOrNull { (kw, _) -> text.contains(kw) }?.second

    fun parseAndResolve(
        rawText: String,
        semesterStartDate: String?,
        totalWeeks: Int,
        courses: List<CourseWithWeeks>,
        existingTweaks: List<ScheduleTweakEntity>,
        referenceToday: LocalDate = LocalDate.now()
    ): ParsedHolidayNoticeResult {
        if (rawText.isBlank()) {
            return ParsedHolidayNoticeResult(emptyList(), emptyList())
        }

        val startLocal = semesterStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val explicitYearInText = EXPLICIT_YEAR_REGEX.find(rawText)?.groupValues?.get(1)?.toIntOrNull()
        val baseYear = startLocal?.year ?: explicitYearInText ?: referenceToday.year
        val isAutumnTerm = startLocal?.monthValue?.let { it >= 8 } ?: false

        fun resolveYearMonthDay(explicitYearStr: String?, month: Int, day: Int): LocalDate? {
            if (month !in 1..12 || day !in 1..31) return null
            val expYear = explicitYearStr?.trim()?.toIntOrNull()
            val y = when {
                expYear != null -> expYear
                startLocal != null && isAutumnTerm && month in 1..2 -> startLocal.year + 1
                else -> baseYear
            }
            return runCatching { LocalDate.of(y, month, day) }.getOrNull()
        }

        // Step 1: 清洗括号星期噪声并展开同月缩写区间与「第X周星期Y」
        var cleaned = normalizeFullwidth(rawText)
        cleaned = UNWRAP_WEEK_DATE_REGEX.replace(cleaned) { it.groupValues[1] }
        cleaned = STRIP_PAREN_WEEKDAY_REGEX.replace(cleaned, "")
        if (semesterStartDate != null) {
            cleaned = WEEK_AND_DOW_REGEX.replace(cleaned) { m ->
                val wk = m.groupValues[1].toIntOrNull()
                val dow = chineseDowToInt(m.groupValues[2])
                val d = wk?.let { ScheduleDateUtils.weekAndDayToDate(semesterStartDate, it, dow) }
                if (d != null) "${d.year}年${d.monthValue}月${d.dayOfMonth}日" else m.value
            }
        }
        cleaned = SAME_MONTH_SHORT_RANGE_REGEX.replace(cleaned) { m ->
            val yr = m.groupValues[1]
            val mo = m.groupValues[2]
            val d1 = m.groupValues[3]
            val d2 = m.groupValues[4]
            "${yr}${mo}月${d1}日至${yr}${mo}月${d2}日"
        }

        // Step 2: 将所有日期统一替换为标准 «YYYY-MM-DD» 令牌
        var lastExplicitYear: String? = null
        val tokenized = FULL_DATE_REGEX.replace(cleaned) { m ->
            val yrRaw = m.groupValues[1].takeIf { it.isNotBlank() }
            if (yrRaw != null) lastExplicitYear = yrRaw
            val mo = m.groupValues[2].toIntOrNull() ?: return@replace m.value
            val dy = m.groupValues[3].toIntOrNull() ?: return@replace m.value
            val effectiveYr = yrRaw ?: if (startLocal != null && isAutumnTerm && mo in 1..2) null else lastExplicitYear
            val resolved = resolveYearMonthDay(effectiveYr, mo, dy)
            if (resolved != null) "«$resolved»" else m.value
        }

        val overallFestival = detectFestivalName(rawText) ?: "放假停课"
        val makeupPairs = linkedMapOf<Pair<LocalDate, LocalDate>, Unit>()
        val workingDates = linkedSetOf<LocalDate>()
        val restDateNames = linkedMapOf<LocalDate, String>()

        fun extractDatesFromChunk(chunk: String): List<LocalDate> {
            val out = mutableListOf<LocalDate>()
            var remainder = chunk
            TOKEN_RANGE_REGEX.findAll(chunk).forEach { rm ->
                val d1 = LocalDate.parse(rm.groupValues[1])
                val d2 = LocalDate.parse(rm.groupValues[2])
                val s = minOf(d1, d2)
                val e = maxOf(d1, d2)
                val span = ChronoUnit.DAYS.between(s, e)
                if (span in 0L..60L) {
                    for (offset in 0L..span) {
                        out += s.plusDays(offset)
                    }
                }
            }
            remainder = TOKEN_RANGE_REGEX.replace(remainder, " ")
            SINGLE_TOKEN_REGEX.findAll(remainder).forEach { sm ->
                out += LocalDate.parse(sm.groupValues[1])
            }
            return out
        }

        // Step 3: 逐句提取调休补课对与放假/上班子句
        val sentences = tokenized.split(Regex("""[。；;！!\n]+""")).map { it.trim() }.filter { it.isNotBlank() }
        for (sentence in sentences) {
            val sentenceFestival = detectFestivalName(sentence)
            var restSentence = sentence

            MAKEUP_TARGET_FIRST_REGEX.findAll(restSentence).forEach { m ->
                val toD = LocalDate.parse(m.groupValues[1])
                val fromD = LocalDate.parse(m.groupValues[2])
                if (fromD != toD) {
                    makeupPairs[fromD to toD] = Unit
                    workingDates += toD
                }
            }
            restSentence = MAKEUP_TARGET_FIRST_REGEX.replace(restSentence, " ")

            MAKEUP_SOURCE_FIRST_REGEX.findAll(restSentence).forEach { m ->
                val fromD = LocalDate.parse(m.groupValues[1])
                val toD = LocalDate.parse(m.groupValues[2])
                if (fromD != toD) {
                    makeupPairs[fromD to toD] = Unit
                    workingDates += toD
                }
            }
            restSentence = MAKEUP_SOURCE_FIRST_REGEX.replace(restSentence, " ")

            // 仅当逗号左侧已自带谓语动词时才切分，保留「9月25日，10月1日至10月10日的课程停课」共享右侧「停课」谓语
            val rawParts = restSentence.split(Regex("""[，,]"""))
            val mergedClauses = mutableListOf<String>()
            var pendingPrefix = ""
            for (part in rawParts) {
                val combined = if (pendingPrefix.isEmpty()) part else "$pendingPrefix，$part"
                if (CLAUSE_ACTION_VERB_REGEX.containsMatchIn(combined)) {
                    mergedClauses += combined
                    pendingPrefix = ""
                } else {
                    pendingPrefix = combined
                }
            }
            if (pendingPrefix.isNotBlank()) {
                if (mergedClauses.isNotEmpty()) {
                    mergedClauses[mergedClauses.lastIndex] = mergedClauses.last() + "，" + pendingPrefix
                } else {
                    mergedClauses += pendingPrefix
                }
            }

            for (clause in mergedClauses) {
                val clauseFestival = detectFestivalName(clause) ?: sentenceFestival ?: overallFestival
                val hasWork = (clause.contains("上班") || clause.contains("上课")) && !clause.contains("停课")
                val hasRest = clause.contains("放假") || clause.contains("停课") || clause.contains("休假") || clause.contains("公休")
                val dates = extractDatesFromChunk(clause)
                if (hasWork && !hasRest) {
                    workingDates.addAll(dates)
                } else if (hasRest) {
                    for (d in dates) {
                        val existingName = restDateNames[d]
                        if (existingName == null || existingName == "放假停课") {
                            restDateNames[d] = clauseFestival
                        }
                    }
                }
            }
        }

        // 排除显式标记为上班/上课及补课目标日的日期
        workingDates.forEach { restDateNames.remove(it) }

        val restEntities = restDateNames.entries
            .sortedBy { it.key }
            .map { (d, label) ->
                HolidayRuleEntity(
                    id = HolidayRangeGrouper.deterministicRestId(d),
                    date = d.toString(),
                    type = "rest",
                    name = label,
                    sourceDayOfWeek = null
                )
            }
        val groupedRest = HolidayRangeGrouper.groupRules(restEntities, semesterStartDate, totalWeeks).map { g ->
            ParsedRestRange(
                startDate = LocalDate.parse(g.startDate),
                endDate = LocalDate.parse(g.endDate),
                name = g.name,
                dayCount = g.dayCount,
                weekSpanLabel = g.weekSpanLabel
            )
        }

        // Step 4: 结合当前课表核算每组补课安排
        val safeWeeks = totalWeeks.coerceAtLeast(1)
        val resolvedMakeups = makeupPairs.keys.map { (fromDate, toDate) ->
            val fromMapped = ScheduleDateUtils.dateToWeekAndDay(semesterStartDate, safeWeeks, fromDate)
            val toMapped = ScheduleDateUtils.dateToWeekAndDay(semesterStartDate, safeWeeks, toDate)
            val fromDow = fromDate.dayOfWeek.value
            val toDow = toDate.dayOfWeek.value

            val fromLabel = "${fromDate.monthValue}月${fromDate.dayOfMonth}日 ${ScheduleDateUtils.formatDayShort(fromDow)}"
            val toLabel = "${toDate.monthValue}月${toDate.dayOfMonth}日 ${ScheduleDateUtils.formatDayShort(toDow)}"

            val alreadyApplied = fromMapped != null && toMapped != null && existingTweaks.any { tw ->
                tw.kind == TweakKind.DAY_MOVE.id &&
                    tw.fromWeek == fromMapped.first &&
                    tw.fromDayOfWeek == fromMapped.second &&
                    tw.toWeek == toMapped.first &&
                    tw.toDayOfWeek == toMapped.second
            }

            val sourceNames = if (fromMapped != null) {
                courses
                    .filter { it.course.dayOfWeek == fromMapped.second && fromMapped.first in it.weekNumbers }
                    .sortedBy { it.course.startSection }
                    .map { it.course.name }
            } else {
                emptyList()
            }

            val targetNames = if (toMapped != null) {
                courses
                    .filter { it.course.dayOfWeek == toMapped.second && toMapped.first in it.weekNumbers }
                    .sortedBy { it.course.startSection }
                    .map { it.course.name }
            } else {
                emptyList()
            }

            val actionable = fromMapped != null &&
                toMapped != null &&
                fromMapped != toMapped &&
                !alreadyApplied &&
                sourceNames.isNotEmpty()

            val note = when {
                semesterStartDate.isNullOrBlank() -> "请先在「学期」页设置第一周周一日期"
                fromMapped == null || toMapped == null -> "超出本学期周次范围，自动跳过"
                alreadyApplied -> "已生效，无需重复调动"
                sourceNames.isEmpty() -> "原日期无排课，当天无需补课"
                targetNames.isNotEmpty() -> "移入 ${sourceNames.size} 门课（合并保留目标日原有 ${targetNames.size} 门课）"
                else -> "移入 ${sourceNames.size} 门课：${sourceNames.joinToString("、")}"
            }

            ParsedMakeupPlan(
                fromDate = fromDate,
                toDate = toDate,
                fromWeek = fromMapped?.first,
                fromDayOfWeek = fromMapped?.second,
                toWeek = toMapped?.first,
                toDayOfWeek = toMapped?.second,
                fromLabel = fromLabel,
                toLabel = toLabel,
                sourceCourseNames = sourceNames,
                targetExistingCourseNames = targetNames,
                alreadyApplied = alreadyApplied,
                isActionable = actionable,
                statusNote = note
            )
        }

        return ParsedHolidayNoticeResult(
            restRanges = groupedRest,
            makeups = resolvedMakeups
        )
    }
}
