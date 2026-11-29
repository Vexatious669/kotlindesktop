package ai.tegmentum.wasmtime4j.jni;

import ai.tegmentum.wasmtime4j.component.ComponentInstance;

/** Work around wasmtime4j 48.0.0-2.0.0 linker instances missing their owning engine handle. */
public final class ProviderInstanceCleanup {
	private ProviderInstanceCleanup() {}

	public static void close(ComponentInstance instance) {
		if (!(instance instanceof JniComponentInstanceImpl)) {
			throw new IllegalStateException("Expected a Wasmtime JNI component instance");
		}
		JniComponentInstanceImpl jniInstance = (JniComponentInstanceImpl) instance;
		JniComponent.JniComponentInstanceHandle handle = jniInstance.getNativeInstance();
		long instanceId = handle.getNativeHandle();
		long engine = ((JniComponentImpl) jniInstance.getComponent()).getEngine().getNativeHandle();
		boolean needsCleanup = handle.getEngineHandle() == 0 && !handle.isClosed();
		try {
			instance.close();
		} finally {
			if (needsCleanup) {
				JniComponent.nativeDestroyComponentInstance(engine, instanceId);
			}
		}
	}

	public static int activeInstances(ai.tegmentum.wasmtime4j.component.ComponentEngine engine) {
		return JniComponent.nativeGetActiveInstancesCount(((JniComponentEngine) engine).getNativeHandle());
	}
}
