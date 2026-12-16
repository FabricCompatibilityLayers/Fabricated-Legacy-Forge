package io.github.fabriccompatibilitylayers.gradle;

import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;

import net.ornithemc.ploceus.api.PloceusGradleExtensionApi;

/**
 * Applies Loom and Ploceus, and adds what Fabricated Legacy Forge needs on top of them.
 *
 * <ul>
 *     <li>the {@code flf} extension, see {@link FlfExtension}</li>
 *     <li>the {@code mcpImplementation} and {@code mcpAtImplementation} configurations, for Forge mods
 *     (in the official namespace) to compile against, see {@link McpModRemapper}</li>
 *     <li>the jars nested in mod dependencies on the development runtime classpath, see {@link NestedModJars}</li>
 * </ul>
 */
public class FlfLoomPlugin implements Plugin<Project> {
	public static final String MCP_IMPLEMENTATION = "mcpImplementation";
	public static final String MCP_AT_IMPLEMENTATION = "mcpAtImplementation";

	@Override
	public void apply(Project project) {
		// Registered before Loom's own afterEvaluate, which resolves the mod dependencies this adds to
		NestedModJars.register(project);

		project.getPluginManager().apply("net.fabricmc.fabric-loom-remap");
		project.getPluginManager().apply("ploceus");

		project.getExtensions().getByType(PloceusGradleExtensionApi.class).setIntermediaryGeneration(2);
		project.getExtensions().create("flf", FlfExtension.class, project);

		// Both hold Forge mods to remap from official to named; the second one used to also have their access
		// transformers remapped, which compiling against them never needed
		Configuration mcpImplementation = project.getConfigurations().create(MCP_IMPLEMENTATION);
		Configuration mcpAtImplementation = project.getConfigurations().create(MCP_AT_IMPLEMENTATION);

		// Registered after Loom's own afterEvaluate, which sets up the mappings this needs
		McpModRemapper.register(project, "implementation", mcpImplementation, mcpAtImplementation);
	}
}
