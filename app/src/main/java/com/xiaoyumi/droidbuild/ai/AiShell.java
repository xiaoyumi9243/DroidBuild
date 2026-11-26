package com.xiaoyumi.droidbuild.ai;

import java.io.File;

/**
 * Bridges the AI bash tool to the app's isolated Termux environment.
 * Implemented on the Kotlin side ({@code AiShellProvider}) where the environment
 * (PREFIX / PATH / JAVA_HOME ...) is already resolved.
 */
public interface AiShell {

    /**
     * A process that runs {@code command} with the build environment's PATH and the given
     * working directory. Never returns null.
     */
    ProcessBuilder newShell(String command, File workDir);
}
