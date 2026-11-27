package com.feature.undercover.game

import kotlin.random.Random

/**
 * 谁是卧底内置精选词库。
 *
 * 选词标准：每对词语共享 1~2 个明显表层特征（适合第一轮互相试探、混淆视听），
 * 但又有至少 1~2 个排他性细节（供第二轮起精准甄别与抓卧底）。
 */
object UndercoverWordBank {

    val builtInPairs: List<WordPair> = listOf(
        // 日常好物 DAILY
        WordPair("牙刷", "牙膏", WordCategory.DAILY),
        WordPair("近视眼镜", "太阳镜", WordCategory.DAILY),
        WordPair("枕头", "抱枕", WordCategory.DAILY),
        WordPair("空调", "电风扇", WordCategory.DAILY),
        WordPair("自行车", "电动车", WordCategory.DAILY),
        WordPair("保温杯", "玻璃杯", WordCategory.DAILY),
        WordPair("雨伞", "雨衣", WordCategory.DAILY),
        WordPair("拖鞋", "凉鞋", WordCategory.DAILY),
        WordPair("日记本", "笔记本", WordCategory.DAILY),
        WordPair("蜡烛", "台灯", WordCategory.DAILY),
        WordPair("香水", "花露水", WordCategory.DAILY),
        WordPair("书包", "行李箱", WordCategory.DAILY),
        WordPair("直梯", "扶梯", WordCategory.DAILY),
        WordPair("创可贴", "绷带", WordCategory.DAILY),
        WordPair("口红", "唇膏", WordCategory.DAILY),
        WordPair("指甲剪", "剪刀", WordCategory.DAILY),
        WordPair("浴巾", "毛巾", WordCategory.DAILY),
        WordPair("纸巾", "湿巾", WordCategory.DAILY),
        WordPair("闹钟", "手表", WordCategory.DAILY),
        WordPair("手套", "袖套", WordCategory.DAILY),

        // 美食饮品 FOOD
        WordPair("牛奶", "豆浆", WordCategory.FOOD),
        WordPair("汉堡", "三明治", WordCategory.FOOD),
        WordPair("包子", "饺子", WordCategory.FOOD),
        WordPair("奶茶", "拿铁", WordCategory.FOOD),
        WordPair("西瓜", "哈密瓜", WordCategory.FOOD),
        WordPair("可乐", "雪碧", WordCategory.FOOD),
        WordPair("火锅", "麻辣烫", WordCategory.FOOD),
        WordPair("薯条", "薯片", WordCategory.FOOD),
        WordPair("冰淇淋", "雪糕", WordCategory.FOOD),
        WordPair("拉面", "米线", WordCategory.FOOD),
        WordPair("烤鸭", "烧鸡", WordCategory.FOOD),
        WordPair("蛋糕", "面包", WordCategory.FOOD),
        WordPair("红茶", "绿茶", WordCategory.FOOD),
        WordPair("番茄", "圣女果", WordCategory.FOOD),
        WordPair("汤圆", "元宵", WordCategory.FOOD),
        WordPair("煎饼果子", "手抓饼", WordCategory.FOOD),
        WordPair("烤红薯", "糖炒栗子", WordCategory.FOOD),
        WordPair("酸奶", "养乐多", WordCategory.FOOD),
        WordPair("烧烤", "铁板烧", WordCategory.FOOD),
        WordPair("小笼包", "生煎包", WordCategory.FOOD),

        // 文娱职场 CULTURE
        WordPair("电影院", "话剧院", WordCategory.CULTURE),
        WordPair("小说", "散文", WordCategory.CULTURE),
        WordPair("漫画", "动画", WordCategory.CULTURE),
        WordPair("微信", "QQ", WordCategory.CULTURE),
        WordPair("小红书", "抖音", WordCategory.CULTURE),
        WordPair("吉他", "尤克里里", WordCategory.CULTURE),
        WordPair("象棋", "围棋", WordCategory.CULTURE),
        WordPair("相声", "小品", WordCategory.CULTURE),
        WordPair("春节", "元宵节", WordCategory.CULTURE),
        WordPair("主持人", "播音员", WordCategory.CULTURE),
        WordPair("加班", "熬夜", WordCategory.CULTURE),
        WordPair("出差", "旅游", WordCategory.CULTURE),
        WordPair("考试", "面试", WordCategory.CULTURE),
        WordPair("演讲", "辩论", WordCategory.CULTURE),
        WordPair("KTV", "演唱会", WordCategory.CULTURE),
        WordPair("游乐场", "动物园", WordCategory.CULTURE),
        WordPair("狼人杀", "剧本杀", WordCategory.CULTURE),
        WordPair("学霸", "学神", WordCategory.CULTURE),
        WordPair("古诗", "歌词", WordCategory.CULTURE),
        WordPair("明信片", "情书", WordCategory.CULTURE),

        // 自然科技 NATURE_TECH
        WordPair("太阳", "月亮", WordCategory.NATURE_TECH),
        WordPair("高铁", "飞机", WordCategory.NATURE_TECH),
        WordPair("冰箱", "冰柜", WordCategory.NATURE_TECH),
        WordPair("键盘", "鼠标", WordCategory.NATURE_TECH),
        WordPair("无人机", "风筝", WordCategory.NATURE_TECH),
        WordPair("流星", "彗星", WordCategory.NATURE_TECH),
        WordPair("森林", "草原", WordCategory.NATURE_TECH),
        WordPair("玫瑰", "月季", WordCategory.NATURE_TECH),
        WordPair("蝴蝶", "蜜蜂", WordCategory.NATURE_TECH),
        WordPair("海豚", "鲸鱼", WordCategory.NATURE_TECH),
        WordPair("云朵", "大雾", WordCategory.NATURE_TECH),
        WordPair("耳机", "音响", WordCategory.NATURE_TECH),
        WordPair("卫星", "空间站", WordCategory.NATURE_TECH),
        WordPair("摄像头", "照相机", WordCategory.NATURE_TECH),
        WordPair("电子书", "平板电脑", WordCategory.NATURE_TECH),
        WordPair("充电宝", "电池", WordCategory.NATURE_TECH),
        WordPair("二维码", "条形码", WordCategory.NATURE_TECH),
        WordPair("指纹解锁", "人脸识别", WordCategory.NATURE_TECH),
        WordPair("火山", "温泉", WordCategory.NATURE_TECH),
        WordPair("地图", "指南针", WordCategory.NATURE_TECH),
    )

    fun byCategory(category: WordCategory): List<WordPair> =
        if (category == WordCategory.ALL) builtInPairs
        else builtInPairs.filter { it.category == category }

    /** 随机抽一对词（50% 概率互换平民词与卧底词，让每一局的新鲜感翻倍）。 */
    fun pick(
        category: WordCategory = WordCategory.ALL,
        excludeSignatures: Set<String> = emptySet(),
        random: Random = Random.Default,
    ): WordPair {
        val pool = byCategory(category).filterNot { pairSignature(it.civilian, it.undercover) in excludeSignatures }
            .ifEmpty { byCategory(category) }
        val chosen = pool[random.nextInt(pool.size)]
        return if (random.nextBoolean()) chosen else chosen.copy(civilian = chosen.undercover, undercover = chosen.civilian)
    }

    fun pairSignature(a: String, b: String): String {
        val x = a.trim().lowercase()
        val y = b.trim().lowercase()
        return if (x <= y) "$x|$y" else "$y|$x"
    }

    fun validateCustomPair(civilianWord: String, undercoverWord: String): String? {
        val c = civilianWord.trim()
        val u = undercoverWord.trim()
        if (c.isEmpty()) return "请填写平民词"
        if (u.isEmpty()) return "请填写卧底词"
        if (c.length > 20 || u.length > 20) return "词语长度不能超过 20 个字"
        if (normalizeWord(c) == normalizeWord(u)) return "平民词与卧底词不能完全相同"
        return null
    }

    fun normalizeWord(word: String): String =
        word.trim()
            .replace(Regex("[\\s「」『』《》\"'“”‘’。，、!！?？]"), "")
            .lowercase()

    fun isWordMatch(guess: String, target: String): Boolean {
        val g = normalizeWord(guess)
        val t = normalizeWord(target)
        return g.isNotEmpty() && g == t
    }
}
