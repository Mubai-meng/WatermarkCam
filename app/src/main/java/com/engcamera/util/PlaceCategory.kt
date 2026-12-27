package com.engcamera.util

/**
 * 类别查询使用 OSM 主标签。只认完整的类别词，输入「天河区便利店」或
 * 「美宜佳便利店」仍按地点名查，避免把限定词和品牌抹掉。
 */
internal enum class PlaceCategory(
    val label: String,
    val tags: List<String>,
    vararg val aliases: String,
) {
    CONVENIENCE("便利店", listOf("shop.convenience"), "便利商店", "小卖部", "士多店", "便利店铺", "convenience store"),
    SUPERMARKET("超市", listOf("shop.supermarket"), "超级市场", "大型超市", "supermarket"),
    PHARMACY("药店", listOf("amenity.pharmacy"), "药房", "大药房", "pharmacy"),
    RESTAURANT("餐馆", listOf("amenity.restaurant", "amenity.fast_food"), "餐厅", "餐饮", "饭店", "restaurant"),
    PARKING("停车场", listOf("amenity.parking"), "停车", "parking"),
    FUEL("加油站", listOf("amenity.fuel"), "gas station", "petrol station"),
    BANK("银行", listOf("amenity.bank"), "bank"),
    HOTEL("酒店", listOf("tourism.hotel", "tourism.motel", "tourism.guest_house"), "宾馆", "旅馆", "hotel"),
    COFFEE("咖啡店", listOf("amenity.cafe"), "咖啡馆", "咖啡", "cafe", "coffee shop"),
    HOSPITAL("医院", listOf("amenity.hospital"), "hospital"),
    SCHOOL("学校", listOf("amenity.school", "amenity.college", "amenity.university"), "school"),
    MALL("商场", listOf("shop.mall"), "购物中心", "mall"),
    PARK("公园", listOf("leisure.park"), "park"),
    BUS("公交站", listOf("highway.bus_stop", "amenity.bus_station"), "公交车站", "巴士站", "bus stop"),
    TOILETS("卫生间", listOf("amenity.toilets"), "厕所", "公厕", "洗手间", "toilets"),
    // 拍摄页「选择地点」面板分类页签（v0.6.81）：完整类别词才触发分类反查。
    ROAD(
        "道路",
        listOf(
            "highway.residential", "highway.service", "highway.unclassified", "highway.tertiary",
            "highway.secondary", "highway.primary", "highway.living_street", "highway.pedestrian",
            "highway.footway", "highway.track",
        ),
        "马路", "街道", "road", "street",
    ),
    COMMUNITY(
        "小区",
        listOf("place.neighbourhood", "place.quarter", "place.hamlet", "landuse.residential", "building.residential"),
        "住宅小区", "居住区", "community",
    ),
    STORE(
        "门店",
        listOf(
            "shop.supermarket", "shop.convenience", "shop.department_store", "shop.mall",
            "shop.clothes", "shop.fashion_accessories", "shop.shoes", "shop.bakery", "shop.butcher",
            "shop.greengrocer", "shop.hairdresser", "shop.beauty", "shop.mobile_phone",
            "shop.electronics", "shop.computer", "shop.hardware", "shop.doityourself", "shop.furniture",
            "shop.jewelry", "shop.books", "shop.toys", "shop.sports", "shop.car_repair", "shop.tyres",
            "shop.optical", "shop.dry_cleaning", "shop.laundry",
        ),
        "店铺", "商店", "store", "shop",
    ),
    OFFICE(
        "写字楼",
        listOf(
            "building.office", "building.commercial", "office.company", "office.it",
            "office.estate_agent", "office.lawyer", "office.financial", "office.insurance",
        ),
        "办公楼", "商务楼", "大厦", "office",
    );

    // 同一个 include 参数的多个值为并集。重复 include 会要求同时匹配所有类别。
    val include = tags.joinToString(",") { "osm.$it" }

    companion object {
        private fun key(text: String) = text.lowercase().replace(" ", "")
        private val byKeyword = buildMap {
            for (category in PlaceCategory.entries) {
                put(key(category.label), category)
                for (alias in category.aliases) put(key(alias), category)
            }
        }

        fun fromQuery(query: String): PlaceCategory? {
            val normalized = key(PlaceSearch.normalizeQuery(query))
            return byKeyword[normalized.removePrefix("附近的").removePrefix("附近")
                .removePrefix("周边的").removePrefix("周边")]
        }
    }
}
