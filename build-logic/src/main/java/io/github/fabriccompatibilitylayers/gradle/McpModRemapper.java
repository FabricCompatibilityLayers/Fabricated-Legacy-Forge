package io.github.fabriccompatibilitylayers.gradle;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;

import net.fabricmc.loom.LoomGradleExtension;
import net.fabricmc.loom.api.mappings.layered.MappingsNamespace;
import net.fabricmc.loom.util.Constants;
import net.fabricmc.loom.util.TinyRemapperHelper;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;
import net.fabricmc.tinyremapper.InputTag;
import net.fabricmc.tinyremapper.NonClassCopyMode;
import net.fabricmc.tinyremapper.OutputConsumerPath;
import net.fabricmc.tinyremapper.TinyRemapper;

/**
 * Remaps Forge mods, which are in the official namespace, to named so that the project can compile against them.
 *
 * <p>Classes in the root package that the mappings do not know (the mods' own {@code mod_*} classes) are moved to
 * {@code net/minecraft/src}, as FML does when it loads them.
 */
final class McpModRemapper {
	private static final String DEFAULT_PACKAGE = "net/minecraft/src/";

	private McpModRemapper() {
	}

	static void register(Project project, String targetConfiguration, Configuration... configurations) {
		project.afterEvaluate(p -> {
			if (p.getState().getFailure() != null) return;

			Set<File> inputs = new LinkedHashSet<>();

			for (Configuration configuration : configurations) {
				inputs.addAll(configuration.resolve());
			}

			if (inputs.isEmpty()) return;

			try {
				project.getDependencies().add(targetConfiguration, project.files(remap(project, new ArrayList<>(inputs))));
			} catch (IOException e) {
				throw new UncheckedIOException("Could not remap Forge mods of " + project.getPath(), e);
			}
		});
	}

	private static List<File> remap(Project project, List<File> inputs) throws IOException {
		LoomGradleExtension loom = LoomGradleExtension.get(project);
		Path mappings = loom.getMappingConfiguration().tinyMappings;
		Path outputDir = project.getLayout().getProjectDirectory().getAsFile().toPath()
				.resolve(".gradle/flf/mcp-mods/" + cacheKey(mappings, inputs));

		List<File> outputs = new ArrayList<>();

		for (File input : inputs) {
			String name = input.getName();
			outputs.add(outputDir.resolve(name.substring(0, name.lastIndexOf('.')) + "-named.jar").toFile());
		}

		if (outputs.stream().allMatch(File::exists)) return outputs;

		project.getLogger().lifecycle(":remapping {} Forge mods to named", inputs.size());

		MemoryMappingTree tree = new MemoryMappingTree();
		MappingReader.read(mappings, tree);
		int official = tree.getNamespaceId(MappingsNamespace.OFFICIAL.toString());

		Set<String> mappedClasses = new HashSet<>();

		for (MappingTree.ClassMapping mapping : tree.getClasses()) {
			mappedClasses.add(mapping.getName(official));
		}

		Set<String> rootClasses = new HashSet<>();

		for (File input : inputs) {
			try (ZipFile zip = new ZipFile(input)) {
				for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements(); ) {
					String entry = entries.nextElement().getName();

					if (entry.endsWith(".class") && entry.indexOf('/') < 0) {
						String className = entry.substring(0, entry.length() - ".class".length());
						if (!mappedClasses.contains(className)) rootClasses.add(className);
					}
				}
			}
		}

		TinyRemapper remapper = TinyRemapper.newRemapper()
				.withMappings(TinyRemapperHelper.create(tree, MappingsNamespace.OFFICIAL.toString(), MappingsNamespace.NAMED.toString(), true))
				.withMappings(acceptor -> rootClasses.forEach(className -> acceptor.acceptClass(className, DEFAULT_PACKAGE + className)))
				.ignoreConflicts(true)
				.build();

		Files.createDirectories(outputDir);

		try {
			List<Path> classpath = new ArrayList<>(loom.getMinecraftJars(MappingsNamespace.OFFICIAL));
			project.getConfigurations().getByName(Constants.Configurations.MINECRAFT_COMPILE_LIBRARIES).getFiles()
					.forEach(file -> classpath.add(file.toPath()));
			remapper.readClassPath(classpath.toArray(Path[]::new));

			List<InputTag> tags = new ArrayList<>();

			for (File input : inputs) {
				InputTag tag = remapper.createInputTag();
				remapper.readInputsAsync(tag, input.toPath());
				tags.add(tag);
			}

			for (int i = 0; i < inputs.size(); i++) {
				Path output = outputs.get(i).toPath();
				Files.deleteIfExists(output);

				try (OutputConsumerPath consumer = new OutputConsumerPath.Builder(output).build()) {
					consumer.addNonClassFiles(inputs.get(i).toPath(), NonClassCopyMode.FIX_META_INF, remapper);
					remapper.apply(consumer, tags.get(i));
				}
			}
		} catch (IOException | RuntimeException e) {
			for (File output : outputs) Files.deleteIfExists(output.toPath());
			throw e;
		} finally {
			remapper.finish();
		}

		return outputs;
	}

	private static String cacheKey(Path mappings, List<File> inputs) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update(Files.readAllBytes(mappings));

			for (File input : inputs) {
				digest.update(input.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
				digest.update(Files.readAllBytes(input.toPath()));
			}

			return HexFormat.of().formatHex(digest.digest()).substring(0, 16);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
