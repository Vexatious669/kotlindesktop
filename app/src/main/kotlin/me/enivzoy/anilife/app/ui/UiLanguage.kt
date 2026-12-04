package me.enivzoy.anilife.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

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
	INTERFACE_LANGUAGE("Interface language (preview)", "界面语言（预览）"),
	LANGUAGE_DESCRIPTION(
		"Only navigation and selected settings are translated so far. Other text remains in English. Chinese preview enables local diagnostic logging.",
		"目前仅翻译了导航和部分设置，其他文字仍为英文。启用中文预览会开启本地诊断日志。",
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
