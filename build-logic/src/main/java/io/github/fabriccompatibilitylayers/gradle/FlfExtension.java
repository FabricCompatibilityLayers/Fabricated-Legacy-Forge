package io.github.fabriccompatibilitylayers.gradle;

import java.io.File;
import java.util.List;

import javax.inject.Inject;

import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Provider;

import net.fabricmc.loom.LoomGradleExtension;
import net.fabricmc.loom.api.mappings.layered.spec.FileSpec;
import net.ornithemc.ploceus.api.PloceusGradleExtensionApi;

import io.github.fabriccompatibilitylayers.gradle.mappings.ForgeMcpMappingsSpec;
import io.github.fabriccompatibilitylayers.gradle.mappings.McpExceptionsProcessor;

public abstract class FlfExtension {
	private final Project project;

	@Inject
	public FlfExtension(Project project) {
		this.project = project;
	}

	/**
	 * Mappings from the MCP data bundled with the given Forge version, see {@link ForgeMcpMappingsSpec}.
	 * Also adds the exceptions MCP lists to the Minecraft jar, see {@link McpExceptionsProcessor}.
	 *
	 * @param names {@code mcp} for MCP names (falling back to SRG names for members MCP did not name),
	 *              {@code searge} for the raw SRG names
	 */
	public Dependency forgeMappings(String forgeVersion, String names) {
		return forgeMappings(forgeVersion, names, project.getRootProject().file("gradle/stubs.tiny"));
	}

	public Dependency forgeMappings(String forgeVersion, String names, File stubs) {
		boolean mcpNames = switch (names) {
		case "mcp" -> true;
		case "searge" -> false;
		default -> throw new IllegalArgumentException("Unknown mapping names " + names + ", expected mcp or searge");
		};
		String minecraftVersion = project.getConfigurations().getByName("minecraft").getDependencies().iterator().next().getVersion();

		if (minecraftVersion.length() == 3) {
			minecraftVersion += ".0";
		}

		String forgeSrcNotation = "net.minecraftforge:forge:" + minecraftVersion + "-" + forgeVersion + ":src@zip";
		FileSpec forgeSrc = FileSpec.create(forgeSrcNotation);

		// The exceptions MCP lists for the methods of the Minecraft jar, see McpExceptionsProcessor
		Configuration forgeSrcFiles = project.getConfigurations().detachedConfiguration(project.getDependencies().create(forgeSrcNotation));
		LoomGradleExtension.get(project).addMinecraftJarProcessor(McpExceptionsProcessor.class, forgeSrcFiles, forgeSrcNotation);

		return ploceus().layeredMappings(builder -> builder.addLayer(new ForgeMcpMappingsSpec(forgeSrc, FileSpec.create(stubs), mcpNames)));
	}

	/**
	 * Depends on all OSL modules but those whose name contains one of {@code excludedModules}.
	 */
	public void dependOsl(String version, List<String> excludedModules) throws Exception {
		ploceus().dependOsl(version);
		project.getConfigurations().getByName("modImplementation").getDependencies().removeIf(dependency ->
				dependency.getGroup() != null && dependency.getGroup().startsWith("net.ornithemc.osl")
						&& excludedModules.stream().anyMatch(dependency.getName()::contains));
	}

	/**
	 * The {@code flf:mappings} custom value for fabric.mod.json, mapping the named entries listed in
	 * the {@code flf_mappings} property to official ones, see {@link FlfMappingsJson}.
	 */
	public Provider<String> mappingsJson() {
		return project.provider(() -> {
			Object entries = project.findProperty("flf_mappings");
			return FlfMappingsJson.create(LoomGradleExtension.get(project).getMappingConfiguration().tinyMappings,
					entries == null ? "" : entries.toString());
		});
	}

	/**
	 * The access widener at {@code output}, generated from the legacy access transformer {@code accessTransformer}
	 * merged with the project's {@code fabric-specific.classtweaker}, see {@link AccessTransformerWidener}.
	 * Generated when first queried, which Loom does once it has set up the mappings.
	 */
	public Provider<RegularFile> accessWidenerFromAt(Object accessTransformer, Object output) {
		AccessTransformerWidener widener = new AccessTransformerWidener(project, project.file(accessTransformer), project.file(output));
		return project.getLayout().file(project.provider(widener::get));
	}

	private PloceusGradleExtensionApi ploceus() {
		return project.getExtensions().getByType(PloceusGradleExtensionApi.class);
	}
}
