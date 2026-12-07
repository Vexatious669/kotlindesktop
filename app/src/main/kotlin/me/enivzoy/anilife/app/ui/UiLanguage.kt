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
    CANCEL("Cancel", "取消"),
    REFRESH("Refresh", "刷新"),
    PREVIOUS("Previous", "上一页"),
    NEXT("Next", "下一页"),
    GRID_COLUMN("%s column", "%s 列"),
    GRID_COLUMNS("%s columns", "%s 列"),
    GRID_ROW("%s row", "%s 行"),
    GRID_ROWS("%s rows", "%s 行"),
    PROVIDER_SCREEN_DESCRIPTION("The video providers AniLife plays through.", "AniLife 用于播放视频的提供商。"),
    PROVIDER_DISABLED("Provider system is currently disabled by the developer. No extensions will load.", "开发者目前已禁用提供商系统，不会加载任何扩展。"),
    PROVIDER_CHECKING("Checking provider status…", "正在检查提供商状态……"),
    PROVIDER_LOADING_STATUS("Loading provider status…", "正在加载提供商状态……"),
    PROVIDER_LOADING("Loading providers…", "正在加载提供商……"),
    PROVIDER_DISABLED_DETAIL("Provider modules on disk are not loaded while the kill switch is active.", "停用开关启用时，不会加载磁盘上的提供商模块。"),
    PROVIDER_RECHECK("Re-check provider status", "重新检查提供商状态"),
    PROVIDER_EMPTY("No Providers Installed", "未安装提供商"),
    PROVIDER_EMPTY_DETAIL("AniLife ships without default providers. Click 'Import' to add a .wasm or .json extension.", "AniLife 不附带默认提供商。点击“导入”以添加 .wasm 或 .json 扩展。"),
    PROVIDER_IMPORT("Import provider (.wasm or .json)", "导入提供商（.wasm 或 .json）"),
    PROVIDER_LIMITS("Modules over 4 MiB or importing WASI HTTP/sockets are unsupported.", "不支持超过 4 MiB 或导入 WASI HTTP/socket 的模块。"),
    PROVIDER_SANDBOX("Imported WebAssembly providers are sandboxed. JSON imports contain an encoded WebAssembly module.", "导入的 WebAssembly 提供商在沙盒中运行。JSON 导入文件包含编码后的 WebAssembly 模块。"),
    PROVIDER_INSTALLED_COUNT("Installed providers · %s", "已安装的提供商 · %s"),
    PROVIDER_VALIDATION_HELP("Modules are checked before running. Ready means the module passed validation, not that streams will work.", "模块会在运行前接受检查。就绪表示模块通过验证，但不保证视频流可用。"),
    PROVIDER_SEARCH("Search providers", "搜索提供商"),
    PROVIDER_SEARCH_PLACEHOLDER("Search providers...", "搜索提供商……"),
    PROVIDER_ALL_STATUSES("All statuses", "所有状态"),
    PROVIDER_READY("Ready", "就绪"),
    PROVIDER_UNSUPPORTED("Unsupported", "不支持"),
    PROVIDER_INVALID("Invalid", "无效"),
    PROVIDER_MATCH_COUNT("%s matching providers", "%s 个匹配的提供商"),
    PROVIDER_NO_MATCHES("No providers match this search and filter.", "没有符合搜索和筛选条件的提供商。"),
    PROVIDER_INSPECT("Inspect %s", "查看 %s"),
    PROVIDER_IMPORTED_SIZE("Imported · %s KB", "已导入 · %s KB"),
    PROVIDER_INSPECTOR("Provider inspector", "提供商详情"),
    INSPECTOR_CLOSE("Close inspector", "关闭详情"),
    INSPECTOR_CLOSE_HINT("Press Esc or click outside to close", "按 Esc 或点击外部关闭"),
    PROVIDER_MISSING("This provider is no longer in the inventory.", "此提供商已不在列表中。"),
    PROVIDER_MODULE("Installed module", "已安装的模块"),
    PROVIDER_SOURCE("Source", "来源"),
    PROVIDER_IMPORTED("Imported", "已导入"),
    PROVIDER_SIZE("Size", "大小"),
    PROVIDER_VALIDATION("Validation", "验证"),
    PROVIDER_STATUS("Status", "状态"),
    PROVIDER_READY_HELP("Ready indicates validation passed; it does not guarantee stream availability.", "就绪表示验证通过，但不保证视频流可用。"),
    PROVIDER_MANAGE("Manage provider", "管理提供商"),
    PROVIDER_REMOVE_CONFIRM("Remove this imported module?", "移除此已导入的模块？"),
    PROVIDER_CONFIRM_REMOVE("Confirm removal", "确认移除"),
    PROVIDER_REMOVE("Remove provider", "移除提供商"),
    NOTICE_DESCRIPTION("New episodes of the titles you follow, and finished downloads", "关注作品的新剧集和已完成的下载"),
    NOTICE_AIRING("Airing", "播出"),
    NOTICE_MARK_ALL_READ("Mark all read", "全部标为已读"),
    NOTICE_CLEAR_HISTORY("Clear all history", "清除所有历史记录"),
    NOTICE_EMPTY_TITLE("Nothing here yet", "暂无通知"),
    NOTICE_EMPTY_MESSAGE("New episodes of the titles in your library and finished downloads show up here.", "媒体库作品的新剧集和已完成的下载将显示在这里。"),
    NOTICE_CLEAR_QUESTION("Clear all history?", "清除所有历史记录？"),
    NOTICE_CLEAR_WARNING("This will permanently remove all notifications from your history.", "这将永久删除历史记录中的所有通知。"),
    NOTICE_CLEAR_ALL("Clear all", "全部清除"),
    NOTICE_MARK_UNREAD("Mark unread", "标为未读"),
    NOTICE_MARK_READ("Mark read", "标为已读"),
    NOTICE_DELETE("Delete notification", "删除通知"),
    NOTICE_THIS_WEEK("This week", "本周"),
    NOTICE_LAST_30_DAYS("Last 30 days", "最近 30 天"),
    NOTICE_OLDER("Over a month ago", "一个月以前"),
    NOTICE_HISTORY_ERROR("Could not update notification history. Please try again.", "无法更新通知历史记录，请重试。"),
    NOTICE_REFRESH_ERROR("Could not refresh notifications. Please try again.", "无法刷新通知，请重试。"),
    INTERFACE_LANGUAGE("Interface language (preview)", "界面语言（预览）"),
    LANGUAGE_DESCRIPTION(
        "Navigation, homepage headings and parts of browsing, providers, notifications and settings are translated. Other text remains in English. Chinese preview enables local diagnostic logging.",
        "导航、首页标题以及部分浏览、提供商、通知和设置已翻译，其他文字仍为英文。启用中文预览会开启本地诊断日志。",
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