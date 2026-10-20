package org.codirex.trace.gradle;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;

/**
 * Adds the Codirex Trace SDK to the debug variant of an Android application.
 * Applying it to any other kind of project fails the build with a clear message.
 */
public class TracePlugin implements Plugin<Project> {

    private static final String ANDROID_APP_PLUGIN = "com.android.application";
    private static final String DEBUG_CONFIGURATION = "debugImplementation";

    @Override
    public void apply(Project project) {
        // Works regardless of the order the two plugins are declared in.
        project.getPlugins().withId(ANDROID_APP_PLUGIN, ignored -> addSdk(project));

        project.afterEvaluate(p -> {
            if (!p.getPlugins().hasPlugin(ANDROID_APP_PLUGIN)) {
                throw new GradleException(
                        "org.codirex.trace can only be applied to an Android application module "
                                + "(com.android.application). Project '" + p.getPath() + "' does not apply it.");
            }
        });
    }

    private static void addSdk(Project project) {
        String notation = sdkNotation();
        // Lazy: debugImplementation may not exist yet when AGP has just been applied.
        project.getConfigurations()
                .matching(c -> c.getName().equals(DEBUG_CONFIGURATION))
                .all(c -> c.getDependencies().add(project.getDependencies().create(notation)));
    }

    private static String sdkNotation() {
        Properties props = new Properties();
        try (InputStream in = TracePlugin.class.getResourceAsStream("/codirex-trace.properties")) {
            if (in == null) {
                throw new GradleException("codirex-trace.properties is missing from the plugin jar");
            }
            props.load(in);
        } catch (IOException e) {
            throw new GradleException("Could not read codirex-trace.properties", e);
        }
        return props.getProperty("sdk.group") + ":" + props.getProperty("sdk.artifact")
                + ":" + props.getProperty("sdk.version");
    }
}
