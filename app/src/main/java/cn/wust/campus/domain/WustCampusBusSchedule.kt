package cn.wust.campus.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class WustBusRoute(
    val title: String,
    val origin: String,
    val destination: String
) {
    HUANGJIAHU_TO_QINGSHAN("黄家湖 → 青山", "黄家湖校区", "青山校区"),
    QINGSHAN_TO_HUANGJIAHU("青山 → 黄家湖", "青山校区", "黄家湖校区"),
    HONGSHAN_TO_HUANGJIAHU("洪山 → 黄家湖", "洪山校区", "黄家湖校区"),
    HUANGJIAHU_TO_HONGSHAN("黄家湖 → 洪山", "黄家湖校区", "洪山校区")
}

data class BusTrip(
    val departureTime: String,
    val routeName: String,
    val stops: String,
    val note: String = ""
)

enum class BusTripStatus {
    DEPARTED,
    NEXT,
    UPCOMING,
    WEEKEND_SUSPENDED
}

data class EvaluatedBusTrip(
    val trip: BusTrip,
    val status: BusTripStatus,
    val minutesUntilDeparture: Int? = null
)

/**
 * 武汉科技大学三校区通勤校车离线时刻表（纯 Kotlin，仅提供静态浏览，不接通知或闹钟）。
 * 数据核对来源：黄家湖校区综合办公室《关于黄家湖校区通勤车运行安排的通知》（www.wust.edu.cn，2025-08-28 发布，2026-11 沿用同套主干线路）。
 */
object WustCampusBusSchedule {
    const val SOURCE_NOTE = "依据黄家湖校区综合办公室通勤车通知整理（周一至周五运行，节假日/运动会调整及实时定位以「车队管家」小程序为准）"

    private const val STOPS_Q2H_YOUYI =
        "青山校区 → 园林路 → 友谊大道126街坊 → 理工大学南门 → 铁机路 → 二桥大队 → 团结路天桥 → 航海学院 → 新生路 → 小东门 → 黄家湖校区"
    private const val STOPS_Q2H_YOUYI_0830 =
        "青山校区 → 抚顺街科大馨苑 → 友谊大道126街坊 → 理工大学南门 → 铁机路 → 二桥大队 → 团结路天桥 → 航海学院 → 新生路 → 小东门 → 黄家湖校区"
    private const val STOPS_Q2H_LINJIANG =
        "青山校区 → 抚顺街科大馨苑 → 园林路临江大道 → 临江大道铁机路 → 新生路 → 红巷 → 张之洞路 → 黄家湖校区"
    private const val STOPS_H2Q_YOUYI =
        "黄家湖校区 → 武昌火车站 → 小东门 → 螃蟹岬 → 新生路 → 武车路 → 湖北大学 → 团结路天桥 → 铁机路 → 华成广场 → 126街坊 → 园林路 → 青山校区"
    private const val STOPS_HS2H_XIONGCHU =
        "洪山校区 → 雄楚大道 → 民族大道时间广场 → 财大东门 → 锦绣龙城 → 三环线 → 黄家湖校区"
    private const val STOPS_HS2H_NANHU_0650 =
        "恒安路兰湖医院 → 建安路 → 武商量贩 → 沃尔玛 → 丁字桥南路 → 大华三期 → 大华一期 → 珞狮南路 → 壕沟 → 三环线 → 黄家湖校区"
    private const val STOPS_HS2H_SHUCHENG =
        "洪山校区 → 书城路金地 → 文馨街大华一期 → 珞狮南路（南湖山庄）→ 壕沟 → 三环线 → 黄家湖校区"
    private const val STOPS_HS2H_NANHU_1300 =
        "洪山校区 → 丁字桥南路 → 平安路 → 武商量贩 → 沃尔玛 → 文治街 → 金地 → 大华一期 → 珞狮南路 → 壕沟 → 三环线 → 黄家湖校区"
    private const val STOPS_H2HS =
        "黄家湖校区 → 三环线 → 壕沟 → 珞狮南路（南湖山庄）→ 文馨街大华一期 → 丁字桥南路沃尔玛 → 文治街 → 书城路 → 洪山校区"

    private val tripsByRoute: Map<WustBusRoute, List<BusTrip>> = mapOf(
        WustBusRoute.HUANGJIAHU_TO_QINGSHAN to listOf(
            BusTrip("12:20", "友谊大道线", STOPS_H2Q_YOUYI),
            BusTrip("16:10", "友谊大道线", STOPS_H2Q_YOUYI),
            BusTrip("17:00", "友谊大道线", STOPS_H2Q_YOUYI),
            BusTrip("17:55", "友谊大道线", STOPS_H2Q_YOUYI),
            BusTrip("20:35", "洪山—青山联程", "黄家湖校区 → 洪山校区 → 青山校区", "晚班经停洪山后往青山")
        ),
        WustBusRoute.QINGSHAN_TO_HUANGJIAHU to listOf(
            BusTrip("06:47", "友谊大道线", STOPS_Q2H_YOUYI),
            BusTrip("06:50", "临江大道线", STOPS_Q2H_LINJIANG),
            BusTrip("08:30", "友谊大道线", STOPS_Q2H_YOUYI_0830),
            BusTrip("12:30", "友谊大道线", STOPS_Q2H_YOUYI)
        ),
        WustBusRoute.HONGSHAN_TO_HUANGJIAHU to listOf(
            BusTrip("06:40", "雄楚大道线", STOPS_HS2H_XIONGCHU),
            BusTrip("06:50", "南湖社区线", STOPS_HS2H_NANHU_0650),
            BusTrip("08:50", "书城路线", STOPS_HS2H_SHUCHENG),
            BusTrip("13:00", "南湖社区线", STOPS_HS2H_NANHU_1300)
        ),
        WustBusRoute.HUANGJIAHU_TO_HONGSHAN to listOf(
            BusTrip("12:20", "三环—书城路线", STOPS_H2HS),
            BusTrip("16:10", "三环—书城路线", STOPS_H2HS),
            BusTrip("17:00", "三环—书城路线", STOPS_H2HS),
            BusTrip("17:55", "三环—书城路线", STOPS_H2HS),
            BusTrip("20:35", "洪山—青山联程", "黄家湖校区 → 洪山校区 → 青山校区", "晚班经停洪山后往青山")
        )
    )

    fun tripsFor(route: WustBusRoute): List<BusTrip> = tripsByRoute[route].orEmpty()

    fun reversedRoute(route: WustBusRoute): WustBusRoute = when (route) {
        WustBusRoute.HUANGJIAHU_TO_QINGSHAN -> WustBusRoute.QINGSHAN_TO_HUANGJIAHU
        WustBusRoute.QINGSHAN_TO_HUANGJIAHU -> WustBusRoute.HUANGJIAHU_TO_QINGSHAN
        WustBusRoute.HONGSHAN_TO_HUANGJIAHU -> WustBusRoute.HUANGJIAHU_TO_HONGSHAN
        WustBusRoute.HUANGJIAHU_TO_HONGSHAN -> WustBusRoute.HONGSHAN_TO_HUANGJIAHU
    }

    fun isWeekday(date: LocalDate = LocalDate.now()): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY

    fun evaluate(
        route: WustBusRoute,
        nowTime: LocalTime = LocalTime.now(),
        isWeekday: Boolean = isWeekday()
    ): List<EvaluatedBusTrip> {
        val trips = tripsFor(route)
        if (!isWeekday) {
            return trips.map { EvaluatedBusTrip(it, BusTripStatus.WEEKEND_SUSPENDED, null) }
        }
        var foundNext = false
        return trips.map { trip ->
            val dep = DailyAgendaResolver.parseTimeOrNull(trip.departureTime)
            if (dep == null) {
                EvaluatedBusTrip(trip, BusTripStatus.UPCOMING, null)
            } else {
                val mins = ChronoUnit.MINUTES.between(nowTime, dep).toInt()
                when {
                    mins < 0 -> EvaluatedBusTrip(trip, BusTripStatus.DEPARTED, null)
                    !foundNext -> {
                        foundNext = true
                        EvaluatedBusTrip(trip, BusTripStatus.NEXT, mins)
                    }
                    else -> EvaluatedBusTrip(trip, BusTripStatus.UPCOMING, mins)
                }
            }
        }
    }
}
