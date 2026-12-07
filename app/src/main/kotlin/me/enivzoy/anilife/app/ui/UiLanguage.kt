package me.enivzoy.anilife.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import me.enivzoy.anilife.app.data.HomeSection

enum class UiLanguage {
    ENGLISH, SIMPLIFIED_CHINESE;

    companion object {
        fun parse(value: String?): UiLanguage = entries.firstOrNull { it.name == value } ?: ENGLISH
    }
}

internal fun englishOverrideEnabled(
    property: String? = System.getProperty("anilife.ui.forceEnglish"),
    environment: String? = System.getenv("ANILIFE_UI_FORCE_ENGLISH"),
): Boolean = property.equals("true", ignoreCase = true) || environment == "1"

internal fun effectiveUiLanguage(saved: UiLanguage, forceEnglish: Boolean = englishOverrideEnabled()): UiLanguage =
    if (forceEnglish) UiLanguage.ENGLISH else saved

internal val LocalUiLanguage = staticCompositionLocalOf { UiLanguage.ENGLISH }

internal enum class UiText(val english: String, val chinese: String) {
    SEARCH("Search (Ctrl+K)", "搜索 (Ctrl+K)"),
    HOME("Home", "首页"),
    BROWSE("Browse", "浏览"),
    SCHEDULE("Schedule", "时间表"),
    LIBRARY("Library", "媒体库"),
    DOWNLOADS("Downloads", "下载"),
    DOWNLOADS_IN_PROGRESS("Downloads in progress", "正在下载"),
    PROVIDERS("Providers", "提供商"),
    RANDOM_PICK("Random pick", "随机选择"),
    NOTIFICATIONS("Notifications", "通知"),
    ENTER_CAVE("Enter The Cave", "进入洞穴"),
    LEAVE_CAVE("Leave The Cave", "离开洞穴"),
    PROFILE("Profile", "个人资料"),
    SETTINGS("Settings", "设置"),
    RECOMMENDED("Recommended", "推荐"),
    PLAYER("Player", "播放器"),
    CAVE("The Cave", "洞穴"),
    SUBTITLES("Subtitles", "字幕"),
    SERVERS("Servers", "服务器"),
    ACCOUNTS("Accounts & sync", "账户与同步"),
    CONTENT("Content", "内容"),
    APPEARANCE("Appearance", "外观"),
    DATA("Data", "数据"),
    DIAGNOSTICS("Diagnostics", "诊断"),
    APP("App", "应用"),
    ABOUT("About", "关于"),
    SEARCH_SETTINGS("Search settings", "搜索设置"),
    SEARCH_RESULTS("Search results", "搜索结果"),
    EXPERIMENTAL("Experimental", "实验性功能"),
    CONTINUE_WATCHING("Continue watching", "继续观看"),
    BECAUSE_YOU_WATCHED("Because you watched...", "因为你观看了……"),
    BECAUSE_YOU_WATCHED_TITLE("Because you watched %s", "因为你观看了 %s"),
    NEW_EPISODES("New episodes", "最新剧集"),
    TRENDING_NOW("Trending now", "当前热门"),
    THIS_SEASON("This season", "本季新番"),
    ALL_TIME_POPULAR("All-time popular", "历来热门"),
    TOP_RATED("Top rated", "评分最高"),
    MOVIES("Movies", "电影"),
    COMING_SOON("Coming soon", "即将推出"),
    MY_LIBRARY("My library", "我的媒体库"),
    ARRANGE_HOME("Arrange Home", "整理首页"),
    CLOSE("Close", "关闭"),
    EMPTY_ROWS("Rows with nothing in them are skipped either way.", "空栏目始终不会显示。"),
    MOVE_UP("Move %s up", "将 %s 上移"),
    MOVE_DOWN("Move %s down", "将 %s 下移"),
    RESET("Reset", "重置"),
    DONE("Done", "完成"),
    BROWSE_DESCRIPTION("Search AniList's catalogue of anime", "搜索 AniList 动画目录"),
    ALL("All", "全部"),
    QUERY_IN_GENRE("\"%s\" in %s", "%2\$s 中的“%1\$s”"),
    RESULTS_FOR("Results for \"%s\"", "“%s”的搜索结果"),
    POPULAR_IN("Popular in %s", "%s 中的热门作品"),
    TITLE_COUNT("· %s titles", "· %s 部作品"),
    NO_TITLES("No titles found", "未找到作品"),
    TRY_SEARCH("Try a different spelling, or clear the genre filter.", "请尝试其他拼写，或清除类型筛选。"),
    SEARCH_ANIME("Search anime…", "搜索动画…"),
    CLEAR_SEARCH("Clear search", "清除搜索"),
    TITLE_LANGUAGE("Anime title display", "动画标题显示"),
    TITLE_LANGUAGE_DESCRIPTION(
        "Choose the AniList title style independently of the interface language. A different title may be used if the preferred one is unavailable.",
        "选择 AniList 标题的显示方式，与界面语言无关。如果首选标题不可用，将使用其他标题。",
    ),
    TITLE_ENGLISH("English", "英语"),
    TITLE_ROMAJI("Romaji", "罗马字"),
    TITLE_NATIVE("Native", "原文"),
    INTERFACE_LANGUAGE("Interface language (preview)", "界面语言（预览）"),
    LANGUAGE_DESCRIPTION(
        "Navigation, homepage headings and parts of browsing and settings are translated. Other text remains in English. Chinese preview enables local diagnostic logging.",
        "导航、首页标题以及部分浏览和设置已翻译，其他文字仍为英文。启用中文预览会开启本地诊断日志。",
    ),
    LANGUAGE_FORCED(
        "English is forced by the launch override. Your saved language is unchanged.",
        "启动选项强制使用英文，已保存的语言设置不会改变。",
    ),
    ;

    fun inLanguage(language: UiLanguage): String = when (language) {
        UiLanguage.ENGLISH -> english
        UiLanguage.SIMPLIFIED_CHINESE -> chinese
    }
}

@Composable
internal fun uiText(key: UiText): String = key.inLanguage(LocalUiLanguage.current)

@Composable
internal fun uiText(key: UiText, vararg arguments: Any): String =
    String.format(java.util.Locale.ROOT, key.inLanguage(LocalUiLanguage.current), *arguments)

internal fun homeSectionKey(section: HomeSection): UiText = when (section) {
    HomeSection.CONTINUE_WATCHING -> UiText.CONTINUE_WATCHING
    HomeSection.BECAUSE_YOU_WATCHED -> UiText.BECAUSE_YOU_WATCHED
    HomeSection.NEW_EPISODES -> UiText.NEW_EPISODES
    HomeSection.TRENDING_NOW -> UiText.TRENDING_NOW
    HomeSection.THIS_SEASON -> UiText.THIS_SEASON
    HomeSection.ALL_TIME_POPULAR -> UiText.ALL_TIME_POPULAR
    HomeSection.TOP_RATED -> UiText.TOP_RATED
    HomeSection.MOVIES -> UiText.MOVIES
    HomeSection.COMING_SOON -> UiText.COMING_SOON
    HomeSection.MY_LIBRARY -> UiText.MY_LIBRARY
}