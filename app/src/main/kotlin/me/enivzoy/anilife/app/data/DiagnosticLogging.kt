package me.enivzoy.anilife.app.data

import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.filter.Filter
import ch.qos.logback.core.spi.FilterReply

object DiagnosticLogging {
	@Volatile var enabled: Boolean = false
}

class DiagnosticFileFilter : Filter<ILoggingEvent>() {
	override fun decide(event: ILoggingEvent): FilterReply =
		if (DiagnosticLogging.enabled) FilterReply.NEUTRAL else FilterReply.DENY
}
