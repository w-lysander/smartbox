package com.smartwardrobe.app.data

/**
 * 内置常用城市坐标：网络不佳或地理编码接口不可用时，仍可手动设置地区，
 * 再按经纬度向 Open-Meteo 取天气。
 */
data class CityRecord(
    val name: String,
    val province: String,
    val lat: Double,
    val lon: Double
)

object CityDirectory {

    val ALL: List<CityRecord> = listOf(
        CityRecord("北京", "北京", 39.9042, 116.4074),
        CityRecord("上海", "上海", 31.2304, 121.4737),
        CityRecord("天津", "天津", 39.3434, 117.3616),
        CityRecord("重庆", "重庆", 29.5630, 106.5516),
        CityRecord("广州", "广东", 23.1291, 113.2644),
        CityRecord("深圳", "广东", 22.5431, 114.0579),
        CityRecord("东莞", "广东", 23.0207, 113.7518),
        CityRecord("佛山", "广东", 23.0215, 113.1214),
        CityRecord("珠海", "广东", 22.2707, 113.5767),
        CityRecord("惠州", "广东", 23.1115, 114.4152),
        CityRecord("中山", "广东", 22.5176, 113.3926),
        CityRecord("汕头", "广东", 23.3540, 116.6820),
        CityRecord("杭州", "浙江", 30.2741, 120.1551),
        CityRecord("宁波", "浙江", 29.8683, 121.5440),
        CityRecord("温州", "浙江", 27.9938, 120.6994),
        CityRecord("绍兴", "浙江", 30.0303, 120.5802),
        CityRecord("嘉兴", "浙江", 30.7522, 120.7500),
        CityRecord("金华", "浙江", 29.0792, 119.6474),
        CityRecord("台州", "浙江", 28.6564, 121.4208),
        CityRecord("湖州", "浙江", 30.8703, 120.0933),
        CityRecord("南京", "江苏", 32.0603, 118.7969),
        CityRecord("苏州", "江苏", 31.2989, 120.5853),
        CityRecord("无锡", "江苏", 31.4912, 120.3119),
        CityRecord("常州", "江苏", 31.8107, 119.9741),
        CityRecord("南通", "江苏", 31.9802, 120.8943),
        CityRecord("徐州", "江苏", 34.2618, 117.1853),
        CityRecord("扬州", "江苏", 32.3942, 119.4129),
        CityRecord("合肥", "安徽", 31.8206, 117.2272),
        CityRecord("芜湖", "安徽", 31.3525, 118.4331),
        CityRecord("阜阳", "安徽", 32.8900, 115.8142),
        CityRecord("福州", "福建", 26.0745, 119.2965),
        CityRecord("厦门", "福建", 24.4798, 118.0894),
        CityRecord("泉州", "福建", 24.8741, 118.6757),
        CityRecord("南昌", "江西", 28.6820, 115.8579),
        CityRecord("九江", "江西", 29.7053, 116.0019),
        CityRecord("赣州", "江西", 25.8311, 114.9350),
        CityRecord("济南", "山东", 36.6512, 117.1201),
        CityRecord("青岛", "山东", 36.0671, 120.3826),
        CityRecord("烟台", "山东", 37.4638, 121.4479),
        CityRecord("潍坊", "山东", 36.7069, 119.1617),
        CityRecord("临沂", "山东", 35.1045, 118.3564),
        CityRecord("淄博", "山东", 36.8131, 118.0548),
        CityRecord("威海", "山东", 37.5128, 122.1204),
        CityRecord("郑州", "河南", 34.7466, 113.6254),
        CityRecord("洛阳", "河南", 34.6197, 112.4540),
        CityRecord("南阳", "河南", 32.9908, 112.5283),
        CityRecord("武汉", "湖北", 30.5928, 114.3055),
        CityRecord("宜昌", "湖北", 30.6919, 111.2865),
        CityRecord("襄阳", "湖北", 32.0090, 112.1224),
        CityRecord("长沙", "湖南", 28.2282, 112.9388),
        CityRecord("株洲", "湖南", 27.8274, 113.1343),
        CityRecord("衡阳", "湖南", 26.8934, 112.5719),
        CityRecord("岳阳", "湖南", 29.3574, 113.1289),
        CityRecord("成都", "四川", 30.5728, 104.0668),
        CityRecord("绵阳", "四川", 31.4675, 104.6796),
        CityRecord("宜宾", "四川", 28.7602, 104.6308),
        CityRecord("乐山", "四川", 29.5521, 103.7656),
        CityRecord("南充", "四川", 30.7953, 106.0827),
        CityRecord("贵阳", "贵州", 26.6470, 106.6302),
        CityRecord("遵义", "贵州", 27.7257, 106.9274),
        CityRecord("昆明", "云南", 25.0389, 102.7183),
        CityRecord("大理", "云南", 25.6065, 100.2676),
        CityRecord("丽江", "云南", 26.8721, 100.2299),
        CityRecord("西双版纳", "云南", 22.0017, 100.7978),
        CityRecord("南宁", "广西", 22.8170, 108.3665),
        CityRecord("桂林", "广西", 25.2736, 110.2900),
        CityRecord("柳州", "广西", 24.3255, 109.4281),
        CityRecord("北海", "广西", 21.4812, 109.1202),
        CityRecord("海口", "海南", 20.0440, 110.1999),
        CityRecord("三亚", "海南", 18.2528, 109.5119),
        CityRecord("西安", "陕西", 34.3416, 108.9398),
        CityRecord("咸阳", "陕西", 34.3296, 108.7093),
        CityRecord("宝鸡", "陕西", 34.3618, 107.2373),
        CityRecord("汉中", "陕西", 33.0776, 107.0238),
        CityRecord("延安", "陕西", 36.5853, 109.4898),
        CityRecord("榆林", "陕西", 38.2852, 109.7345),
        CityRecord("兰州", "甘肃", 36.0611, 103.8343),
        CityRecord("天水", "甘肃", 34.5809, 105.7249),
        CityRecord("敦煌", "甘肃", 40.1421, 94.6620),
        CityRecord("西宁", "青海", 36.6171, 101.7782),
        CityRecord("银川", "宁夏", 38.4872, 106.2309),
        CityRecord("乌鲁木齐", "新疆", 43.8256, 87.6168),
        CityRecord("喀什", "新疆", 39.4704, 75.9898),
        CityRecord("伊犁", "新疆", 43.9169, 81.3241),
        CityRecord("拉萨", "西藏", 29.6520, 91.1721),
        CityRecord("呼和浩特", "内蒙古", 40.8426, 111.7492),
        CityRecord("包头", "内蒙古", 40.6574, 109.8403),
        CityRecord("鄂尔多斯", "内蒙古", 39.6086, 109.7810),
        CityRecord("沈阳", "辽宁", 41.8057, 123.4315),
        CityRecord("大连", "辽宁", 38.9140, 121.6147),
        CityRecord("鞍山", "辽宁", 41.1086, 122.9946),
        CityRecord("丹东", "辽宁", 40.0008, 124.3563),
        CityRecord("长春", "吉林", 43.8171, 125.3235),
        CityRecord("吉林", "吉林", 43.8378, 126.5495),
        CityRecord("延吉", "吉林", 42.8912, 129.5089),
        CityRecord("哈尔滨", "黑龙江", 45.8038, 126.5349),
        CityRecord("大庆", "黑龙江", 46.5891, 125.1037),
        CityRecord("齐齐哈尔", "黑龙江", 47.3543, 123.9180),
        CityRecord("石家庄", "河北", 38.0428, 114.5149),
        CityRecord("唐山", "河北", 39.6304, 118.1804),
        CityRecord("保定", "河北", 38.8739, 115.4646),
        CityRecord("廊坊", "河北", 39.5379, 116.6836),
        CityRecord("邯郸", "河北", 36.6255, 114.5391),
        CityRecord("秦皇岛", "河北", 39.9354, 119.6005),
        CityRecord("张家口", "河北", 40.7686, 114.8869),
        CityRecord("承德", "河北", 40.9510, 117.9634),
        CityRecord("太原", "山西", 37.8706, 112.5489),
        CityRecord("大同", "山西", 40.0768, 113.3001),
        CityRecord("运城", "山西", 35.0263, 111.0036),
        CityRecord("临汾", "山西", 36.0880, 111.5190)
    )

    /** 首页常用的热门城市，供一键选择。 */
    val HOT: List<String> = listOf("北京", "上海", "广州", "深圳", "杭州", "成都", "重庆", "武汉", "南京", "西安")

    fun find(name: String): CityRecord? = ALL.firstOrNull { it.name == name }

    /** 按城市名或省份做本地匹配，输入即出结果，不依赖网络。 */
    fun search(keyword: String): List<CityResult> {
        val key = keyword.trim()
        if (key.isEmpty()) return emptyList()
        return ALL.asSequence()
            .filter { it.name.contains(key) || it.province.contains(key) }
            .sortedBy { if (it.name == key) 0 else if (it.name.startsWith(key)) 1 else 2 }
            .take(20)
            .map { city ->
                CityResult(
                    name = city.name,
                    region = "${city.province} · 中国",
                    lat = city.lat,
                    lon = city.lon
                )
            }
            .toList()
    }
}
