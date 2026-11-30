package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.filter.Filter
import ch.qos.logback.core.spi.FilterReply

object DiagnosticLogging {
	@Volatile var enabled: Boolean = false
	@Volatile internal var suppressedForSession: Boolean = false
	val active: Boolean get() = enabled && !suppressedForSession

	fun suppressForSession() {
		suppressedForSession = true
		me.enivzoy.anilife.core.diagnostics.ActionBreadcrumbs.suppressForSession()
		me.enivzoy.anilife.core.diagnostics.MemoryProfiler.stop()
	}
}

class DiagnosticFileFilter : Filter<ILoggingEvent>() {
	override fun decide(event: ILoggingEvent): FilterReply =
		if (DiagnosticLogging.active) FilterReply.NEUTRAL else FilterReply.DENY
}
