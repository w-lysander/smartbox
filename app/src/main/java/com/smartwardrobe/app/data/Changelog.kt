package com.smartwardrobe.app.data

data class VersionNote(
    val version: String,
    val date: String,
    val items: List<String>
)

/** 应用内更新日志，随版本发布同步维护。 */
object Changelog {

    val NOTES = listOf(
        VersionNote(
            version = "1.20.1",
            date = "2026-12-27",
            items = listOf(
                "新增「套装」组合：添加衣物时选择套装分类，可从衣橱已添加的衣物中多选单品组合成一套",
                "套装自动汇总名称、颜色与平均保暖度，没有单独拍照时自动用第一件单品做封面",
                "衣橱卡片显示套装包含的件数，点开套装可随时增删单品"
            )
        ),
        VersionNote(
            version = "1.20.0",
            date = "2026-12-25",
            items = listOf(
                "新增圣诞主题：圣诞红与松绿配色，桌面图标换成金色星星与圣诞树",
                "智能识别优化：补全品类同义词，羽绒裤、雪地靴、贝雷帽等更容易识别正确",
                "视觉识别提示更严谨，英文颜色自动转成中文",
                "新增每日穿搭提醒，每天早上 8:30 提醒一次，可随时关闭"
            )
        ),
        VersionNote(
            version = "1.19.0",
            date = "2026-12-22",
            items = listOf(
                "新增桌面小组件，可在桌面直接查看今日穿搭、旅行计划、DIY 穿搭或历史穿搭",
                "「我的 - 桌面小组件」可切换展示内容，切换后小组件立即刷新",
                "小组件点击可直接打开拾衣，每 30 分钟自动刷新一次"
            )
        ),
        VersionNote(
            version = "1.18.3",
            date = "2026-12-22",
            items = listOf(
                "检查更新时若本地已存在同版本安装包，直接打开安装，不再重复下载",
                "安装包大小与发布记录不一致时自动清理残包，避免装到损坏文件"
            )
        ),
        VersionNote(
            version = "1.18.2",
            date = "2026-12-22",
            items = listOf(
                "修复首页搭配说明最后一行被卡片裁切、显示不全",
                "多行说明文字改用比例行距，系统字体放大时也不会被截断"
            )
        ),
        VersionNote(
            version = "1.18.1",
            date = "2026-12-22",
            items = listOf(
                "检查更新的版本号改为标题下方的副标题，所有功能行对齐一致",
                "修复首页与「我的」页底部内容被导航栏遮挡",
                "统一底部导航图标尺寸，平衡各图标视觉大小"
            )
        ),
        VersionNote(
            version = "1.18.0",
            date = "2026-12-22",
            items = listOf(
                "新增应用内检查更新，可从 GitHub 直接下载并安装新版本",
                "新增帮助与反馈页面，可查看常见问题并提交问题",
                "新增更新日志，回顾每个版本的变化"
            )
        ),
        VersionNote(
            version = "1.17.0",
            date = "2026-12-22",
            items = listOf(
                "首个正式版发布到 GitHub",
                "新增秋衣、睡衣、睡裤、套装分类",
                "修复部分界面文字显示不全"
            )
        ),
        VersionNote(
            version = "1.16.0",
            date = "2026-12-22",
            items = listOf(
                "下载本地模型后自动启用，修复推荐提示 AI 不可用",
                "AI 设置可直接选择手机里已安装的模型",
                "本地模型下载与删除按钮重新排版",
                "新增图像识别模型配置与图像识别入口"
            )
        ),
        VersionNote(
            version = "1.15.0",
            date = "2026-12-21",
            items = listOf(
                "新增 GLM-4V、通义 VL 等图像识别模型预设",
                "推荐加入颜色搭配，换一套更随机",
                "AI 推荐按类别、标签和颜色挑选衣物"
            )
        ),
        VersionNote(
            version = "1.14.0",
            date = "2026-12-21",
            items = listOf(
                "支持同时保留多个本地模型并切换",
                "新增速度优先模式，出字更快",
                "AI 设置可清空对话记忆"
            )
        ),
        VersionNote(
            version = "1.13.0",
            date = "2026-12-20",
            items = listOf(
                "支持修改历史穿搭",
                "支持导出、导入衣物数据",
                "新增旅行计划与未来穿搭",
                "新增衣物利用率统计"
            )
        ),
        VersionNote(
            version = "1.12.0",
            date = "2026-12-20",
            items = listOf(
                "试穿支持多选内衣、内裤、秋裤与多件内搭",
                "穿戴预览支持一键展示与附加单品"
            )
        ),
        VersionNote(
            version = "1.11.0",
            date = "2026-12-20",
            items = listOf(
                "新增一键分类与打标签",
                "新增围巾、手套、项链、玩偶等分类",
                "支持旋转衣物照片"
            )
        )
    )
}
